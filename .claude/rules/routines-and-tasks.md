---
paths:
  - "**/routinemanager/api/DailyRoutineController.java"
  - "**/routinemanager/api/DefaultRoutineController.java"
  - "**/routinemanager/api/TaskPaletteController.java"
  - "**/routinemanager/service/DailyRoutineService.java"
  - "**/routinemanager/service/DefaultRoutineService.java"
  - "**/routinemanager/service/RoutineViewService.java"
  - "**/routinemanager/service/TaskColorService.java"
  - "**/routinemanager/service/UserService.java"
  - "**/routinemanager/service/aitools/*RoutineAiTools.java"
  - "**/routinemanager/funcs/TaskTimeFunctions.java"
  - "**/routinemanager/funcs/TaskChangeRules.java"
  - "**/routinemanager/funcs/DayRules.java"
  - "**/routinemanager/config/TaskPaletteProperties.java"
  - "**/routinemanager/model/*Routine.java"
  - "**/routinemanager/model/DailyTask.java"
  - "**/routinemanager/model/RoutineTaskTemplate.java"
  - "**/routinemanager/model/User.java"
  - "**/routinemanager/*/*Routine*Test.java"
  - "**/routinemanager/*/Task*Test.java"
---

# Routines and tasks

Specs: `../specs/.done.F005-i-want-color-to-be-persisted/`, `.done.F011-sleep-task/`, `.done.F012-make-reset-day-reset-to-default-routine/`, `.done.F018-undo-action/`, `.done.T002-improvement-for-ux-at-timeline-change/`.

## Model
- `User`: UUID id, email (unique in the DB, B018), username, `onboardCompleted`; `@OneToMany` default routines.
- Registration (`UserService.createUserAndDefaultRoutine()`) creates one empty default routine: "Daily Routine" (DAILY).
- `DefaultRoutine`: the template (`RoutineTypeEnum`: DAILY = the one daily routine, for every day of the week; WEEKEND = dormant since F045, stored but never copied into a day); holds `RoutineTaskTemplate`s. At most one per (user, type), unique in the DB (B017). Look it up with `findByUserAndRoutineType` (there is deliberately no `findByUser`).
- `DailyRoutine`: one per (user, date), unique in the DB; creation locks the user row (B017). Holds `DailyTask`s.
- `DailyTask` / `RoutineTaskTemplate`: `startTime` (LocalTime), `durationMinutes`, name, description, `color`; read-only JSON `endTime`. `DailyTask` adds `completed` (F025: nullable; null = untouched, shown done once start + duration has passed; `false` = marked not done) and `todoId` (F030: the linked to-do, read-only; a linked task's `completed` is never null and syncs with the to-do, see `todos.md`).
- `GET /api/v1/default-routine/users/{userId}?type=DAILY|WEEKEND` (default DAILY): `WEEKEND` creates an empty weekend routine if missing (idempotent). The `WEEKEND` API (this, task-changes, copy) stays so an already open old frontend works and the type can come back (specs `../specs/F045-remake-onboarding/`). Invalid `type` → 400.

## Ownership (B021)
- Every legacy user-id, routine-id and task-id endpoint checks the caller in `RoutineViewService`, before any change: unknown (or null) id → 404 `Routine not found` / `Task not found`, someone else's → 403. A task batch is checked as a whole. Deletes skip ids that no longer exist (a stale board may delete twice).
- `DailyRoutineService` / `DefaultRoutineService` don't check ownership (Buddy's tools and to-do scheduling scope by user): a new endpoint must go through `RoutineViewService` or `CurrentUserGuard`.
- Ids in a create or replace body are ignored (the services clear them): the rows are always new.

## Creating days
- `getOrCreateDailyRoutine()`: today only, clones from the template if missing. Other dates → a transient (unsaved) empty routine; no silent writes.
- `ensureDailyRoutine()`: explicit create for any date; always persists and clones from the template.
- `DefaultRoutineService.resolveTemplateFor(user)` gives the template for every new day (the two methods above, the plan sweep): always DAILY.
- F028: creating a missing day beyond `today + app.ahead-planning.days` (default 7) → 400 `Days more than N days ahead can't be planned`, on every create path (POST ensure, Reset day, Buddy copy-routine); existing days unaffected. Spec `../specs/F028-ahead-planning/`.
- Past-date daily routines are frozen for Buddy: no time changes, only content/completion/colour edits (`funcs/DayRules`).

## Time rules
- Overlap (T002): no auto-push; overlapping tasks keep their times. `TaskTimeFunctions.requireOverlapCap()`: at most 3 tasks per moment (24h cycle) → 409 `A time slot can hold at most 3 tasks.` on add/update. Checked on the request's end result (changed tasks only), all or nothing.
- Overnight (F011): one row (`startTime` + full `durationMinutes`; `endTime` may be earlier than `startTime`). Add/update reject `durationMinutes` outside 1–1440 → 400 (`TaskTimeFunctions.requireValidDuration`).

## Colours (F005)
- `color` = a palette id (e.g. `green`, follows the UI theme) or an exact `#RRGGBB`. Invalid → 400.
- Palette: `app.task-palette.colors` in `application.yml` (`TaskPaletteProperties`, validated at startup). List order = round-robin order (`GET /api/v1/task-palette` returns it in that order). Never rename/remove an id.
- `TaskColorService` assigns colours on every create path (`addDefaultTasks`, `addDailyTasks`, full replace of a default routine; AI tools go through these):
  - no colour → `palette[colorCursor]`, the routine's cursor advances;
  - the next id sent explicitly also advances;
  - any other valid colour is kept, no advance;
  - same-named tasks in one request share a colour.
- Update changes the colour only when one is sent (null keeps it).
- Routines expose a read-only `nextColor` (filled by the service); `colorCursor` is `@JsonIgnore`.
- Cloning a template into a day copies each task's colour and the cursor.
- Tasks from before F005 have `color = null`; deliberately no backfill or special handling.
- Buddy's task tools take an optional palette id (case-insensitive); hex or unknown names are refused with a reply listing the palette. The tool descriptions use `TaskColorService.PALETTE_IDS_HINT`: keep it in sync with `application.yml`.

## Bulk actions (F012, F018)
- Reset day: `POST /api/routine-manager/daily-routine/{userId}/{date}/reset` → 204. One transaction replaces every task of the day with a fresh copy of `resolveTemplateFor(user)` (not done; cursor from the template), creating the day if missing. Past date → 400 `Past days can't be reset`. Reflection and chat are untouched.
- Copy weekday → weekend: `POST /api/v1/default-routine/users/{userId}/copy-weekday-to-weekend` → 204. One transaction replaces the WEEKEND tasks (and cursor) with copies of the DAILY ones.
- Task changes (undo/redo): `POST /api/routine-manager/daily-routine/{userId}/{date}/task-changes` and `POST /api/v1/default-routine/users/{userId}/task-changes?type=DAILY|WEEKEND` apply `{create, update, delete}` to one routine in one transaction (all or nothing) → `{createdIds}` in request order (the UI uses them only for undo/redo).
  - Routine by (user, date | type), else 404 `Daily routine not found` / `Default routine not found`. Update/delete ids must be tasks of that routine, else 404 `Task not found`.
  - Input rules, pure `funcs/TaskChangeRules` (400s before the 404): ≤ 500 changes, name required ≤ 255, description ≤ 255, start required, duration 1–1440, each id once across update + delete.
  - Created tasks are stored exactly as sent (colour as sent, null stays null, no assignment, cursor untouched). `completed` applies to daily tasks only. Daily `create[].todoId` restores a to-do link (F030); deletes are flushed before creates.
  - The 3-task cap is checked once on the result (created + time-changed tasks) → 409.
- Task categories (F026): `task_category` per user (name ≤ 40 unique ignoring case, `color` palette id only (no hex; null on create → next palette colour, null on update keeps), includes/purpose ≤ 300, max 30; 5 defaults seeded at sign-up in `UserService`). CRUD at `/api/v1/users/{userId}/task-categories` (`TaskCategoryService`; 400 bad input / 31st, 404 not yours, 409 duplicate). Delete nulls `category_id` on both task tables and `todo` in the service (not the FK), so tasks stay.
  - Tasks carry a plain `UUID categoryId` (`RoutineTaskTemplate`, `DailyTask`, views, `RoutineTaskInput`). It always replaces on update (null = uncategorised), in task-changes and the legacy `PUT .../tasks`; non-owner ids → 400 `Unknown category` (`TaskCategoryService.requireOwned`). Buddy's update tools copy the stored one, so Buddy keeps it.
  - Buddy sees each task's category name in its page text and read tools; the add/update tool descriptions name category (B019).
  - Copied with the task: template → day (`copyTemplateTasks`), DAILY → WEEKEND (copy endpoint). Activity detail lists `category` when it changes.
