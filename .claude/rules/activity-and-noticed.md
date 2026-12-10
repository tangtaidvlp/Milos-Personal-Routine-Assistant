---
paths:
  - "**/routinemanager/service/activity/**/*.java"
  - "**/routinemanager/service/noticed/**/*.java"
  - "**/routinemanager/service/cronjobs/**/*.java"
  - "**/routinemanager/service/UserTimeService.java"
  - "**/routinemanager/service/DailyRoutineService.java"
  - "**/routinemanager/api/ActivityController.java"
  - "**/routinemanager/api/NoticedItemController.java"
  - "**/routinemanager/api/CronSupportController.java"
  - "**/routinemanager/api/UserSettingsController.java"
  - "**/routinemanager/funcs/ActivityChangeRules.java"
  - "**/routinemanager/funcs/DayOutcomeRules.java"
  - "**/routinemanager/funcs/Noticed*.java"
  - "**/routinemanager/funcs/UserZoneRules.java"
  - "**/routinemanager/config/NoticedProperties.java"
  - "**/routinemanager/model/Activity*.java"
  - "**/routinemanager/model/Noticed*.java"
  - "**/routinemanager/*/Activity*Test.java"
  - "**/routinemanager/*/DayOutcome*Test.java"
  - "**/routinemanager/*/Noticed*Test.java"
  - "**/routinemanager/*/*Zone*Test.java"
  - "**/routinemanager/*/PlanSweep*Test.java"
---

# Activity history, plan sweep (F020) and what Buddy noticed (F021)

Specs: `../specs/F020-activity-history/`, `../specs/F021-buddy-shared-context/`.

## User time zone
- The UI sends the device IANA zone: `PUT /api/v1/users/{userId}/time-zone` → 204; 400 `Unknown time zone`. Sent at session start and when the tab becomes visible with a changed zone.
- Stored in `users.time_zone` (null = server zone). Pure rule: `funcs/UserZoneRules`.
- `UserTimeService.today(user)` drives: Today's default date, auto-create of today's plan, past/future rules (reset, reflection, Buddy's past-day rule), "Today's date" in Buddy's prompts.
- `users.created_at` is set at registration (null for older users).

## Plan sweep
- `DailyTaskSpawningJob`, every 15 min (`app.plan-sweep.cron`): per distinct stored zone (and the server zone for users without one), creates today's plan for users still missing it. One transaction per user; a failure is logged and the next user continues.

## Activity records
- `activity_record`: insert-only, ids only, no relations. One row per plan change: `kind` (`ADDED, CHANGED, DONE, NOT_DONE, REMOVED, DAY_RESET`), `actor` (`USER, BUDDY`), plan date (column `plan_date`, field `day`), task id/name, `detail` for CHANGED.
- `DailyRoutineService.addDailyTasks/updateDailyTasks/deleteDailyTasks` take the `ActivityActor`: REST controller → `USER`; `DailyRoutineAiTools` → `BUDDY` (set server-side, never from model output). `applyTaskChanges` and `resetToDefault` record `USER`.
- `service/activity/ActivityRecorder` (`Propagation.MANDATORY`) saves the records in the change's transaction, so a refused or failed change leaves none. Owner and day come from the stored routine.
- A day created from the routine records nothing.
- What a task update produces: pure `funcs/ActivityChangeRules`.
- `ActivityRetentionJob`: daily (`app.activity.retention-cron`), bulk-deletes records older than `retention-days` (90).

## Day outcomes
- `GET /api/v1/users/{userId}/activity/days?from&to`: ≤ 90 days, else 400 `Range must be at most 90 days`. Computed on read from the plan; no outcome table.
- Each finished day (from the account's first local day up to yesterday, user's zone) is `PLANNED` (tasks split into `done`/`dropped`) or `NO_PLAN` (no tasks). `routineItems` count planned/done/dropped per routine item.
- `DailyTask.routine_item_id`: plain UUID, `@JsonIgnore`, no FK. Set only when a day is copied from the routine (create or reset); survives rename/delete of the item.
- In-process API for F021/F023: `ActivityHistoryService.dayOutcomes(user, from, to)`; rules in `funcs/DayOutcomeRules`.

## What Buddy noticed (F021)
- `noticed_item`: one row per (user, kind, subject); `ACTIVE`/`CLEARED`; text from fixed templates, never from the model. Plus `users.noticed_checked_on`.
- `NoticedItemsJob`, every 15 min (`app.noticed.cron`): per zone, users not yet checked for their local day get `NoticedItemService.check(user, today)`:
  1. `dayOutcomes(today-14, today-1)`;
  2. `funcs/NoticedPatternRules`: kinds `REPEATED_DROP`, `NO_PLAN_DAYS`, `COMPLETION_CHANGE`, `ALWAYS_DONE`; thresholds `app.noticed.*`;
  3. `funcs/NoticedItemRules.reconcile`: new → active; gone → delete; cleared items return only with enough evidence days after `cleared_on`; cleared rows are deleted after 7 days;
  4. `noticed_checked_on = today`. A failure is logged and retried on the next run.
- `GET /api/v1/users/{userId}/noticed-items` → `{items[id, kind, text, noticedOn]}`, newest first. `DELETE …/{itemId}` → 204 (404 `Noticed item not found`); `DELETE …` clears all (204).
- Setting `showBuddyNoticed` only hides the section in the UI.

## Manual cron triggers
- `CronSupportController`, `POST /api/support/cron/<name>`, profiles `local`, `fast`, `test` only (absent in `prod`): `spawn-daily-task`, `activity-retention`, `noticed-check`.
