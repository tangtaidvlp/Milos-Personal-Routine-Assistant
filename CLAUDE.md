# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project status (as of 2026-11-24)

- **Phase:** pre-production. Production phase 1 schema rules apply: Flyway owns the schema (2026-12-01); the backend runs only locally; CI/CD hardening is deferred for cost.
- **Done:** F004 chat history, F005 task colours, F006 user settings, F007 reflection, F008 test structure, F011 overnight tasks, F012 reset day (`specs/.done.*`).
- **Open bugs** (`AI-project-docs/bugs/`; remove a row when its bug is closed):

| Bug | Severity | Problem |
|---|---|---|
| bug-0002 | High | Default/daily routine endpoints don't check that the routine belongs to the caller |
| bug-0006 | High once `prod` is used | `prod` (open-in-view off) returns 500 on routine reads: entities are serialised directly |
| bug-0004 | Medium | Logout doesn't revoke the stored refresh token |
| bug-0005 | Medium | Buddy's update/delete tools fail without an open Hibernate session |
| bug-0007 | Medium | Deployed `test` profile exposes the cron support endpoint; CI deploy sets no profile |

## Commands

```bash
# Run with the default profile (`local` → PostgreSQL; start the DB first)
docker compose up -d database   # PostgreSQL on port 5469
./gradlew bootRun

# Run without a DB (H2 in-memory, `fast` profile)
SPRING_PROFILES_ACTIVE=fast ./gradlew bootRun
# -Pprofile is NOT read by bootRun; it only applies to runRelease

# Build executable JAR → build/libs/
./gradlew build -x test        # skip tests for speed
./gradlew build                 # with tests

# Release task: bootJar → release/routinemanager-<version>.jar
./gradlew release

# Run the release JAR (with optional profile)
./gradlew runRelease -Pprofile=local

# Tests (see "Testing strategy")
./gradlew test                                       # H2
./gradlew test -PtestDb=postgres                     # Testcontainers Postgres, like CI
./gradlew test --tests '*SignInComponentTest'        # one class
```

## Architecture

**Spring Boot 4.1 + Java 25 + Gradle** backend for the Routine Manager app. REST API with JWT auth, PostgreSQL persistence, and Gemini AI chat integration.

### Profile strategy

| Profile | DB | Auth | Purpose |
|---------|----|------|---------|
| `fast` | H2 in-memory | Disabled (`allowAll=true`) | Quick local dev, no DB setup |
| `local` (default, set in `application.yml`) | PostgreSQL (localhost:5469) | Disabled (`allowAll=true`) | Full local stack |
| `test` | H2 or Testcontainers Postgres in the test suite (`src/test/resources/application-test*.yml`); the EC2 backend also runs this profile | Enabled (JWT filter) | Automated tests; deployed backend |
| `sit` | PostgreSQL (localhost:5469) | Enabled (JWT filter) | Staging/integration testing |
| `prod` | External PostgreSQL | Enabled (JWT filter) | Production |

### Domain model

- **User** — `UUID` id, email (unique in the DB, B018), username, `onboardCompleted` flag. Has `@OneToMany` default routines. On registration, `UserService.createUserAndDefaultRoutine()` creates the user + two empty default routines: "Weekday Routine" (DAILY) and "Weekend Routine" (WEEKEND).
- **DefaultRoutine** — template with `RoutineTypeEnum` (DAILY = weekday, WEEKEND). Owned by a User; **at most one per type per user** — always look up with `findByUserAndRoutineType` (there is deliberately no `findByUser`). Contains `RoutineTaskTemplate` tasks. Unique in the DB (B017). Used as the blueprint for cloning into daily routines.
- **DailyRoutine** — a specific date's routine for a user. Auto-created from the default routine template. One per (user, date), unique in the DB; creation locks the user row (B017). Contains `DailyTask` instances.
- **DailyTask** / **RoutineTaskTemplate** — both have `startTime` (LocalTime), `durationMinutes`, name, description, `color`. DailyTask adds `completed` boolean. Both compute `endTime` as a read-only JSON property.
- **Task colors (F005, `specs/.done.F005-i-want-color-to-be-persisted/`)** — `color` is a palette id (e.g. `green`, follows the UI theme) or an exact `#RRGGBB`. The palette lives in `application.yml` (`app.task-palette.colors`, `TaskPaletteProperties`, validated at startup; list order = round-robin order; never rename/remove an id). `TaskColorService` assigns colors on every create path (`addDefaultTasks`, `addDailyTasks`, full-replace of a default routine; AI tools go through these): no color → `palette[colorCursor]` and the routine's `colorCursor` advances; the next id sent explicitly also advances; any other valid color is kept without advancing; same-named tasks in one request share a color. Updates change the color only when one is sent (null keeps it). Invalid colors → 400. Routines expose a read-only `nextColor` (filled by the service; `colorCursor` is `@JsonIgnore`). Cloning a default routine into a day copies each task's color and the cursor. Tasks from before F005 have `color = null`; there is deliberately no backfill or special handling.
- **DailyReflection / ReflectionTask (F007, `specs/.done.F007-reflection/`)** — what really happened on a day, next to the plan (`DailyRoutine`). Tables `daily_reflection` (unique user + date, `color_cursor`, `feedback_text`/`feedback_at`, `content_updated_at`) and `reflection_task` (`planned_task_id` = plain UUID link to the `daily_task` it was copied from, no FK; null = unplanned). `service/reflection/ReflectionService` creates it on demand (copies the plan **once**, never re-syncs) and **never writes the plan** — not even `ensureDailyRoutine` for a past day without one. Today and past dates only (future → 400). Reflection tasks are never shifted for overlaps. Every task id is looked up inside the (user, date) reflection (404 otherwise). `ReflectionComparisonService` groups tasks as AS_PLANNED / CHANGED (same link, other time or duration) / SKIPPED / UNPLANNED (no link, a dangling link, or a 2nd link to one plan task) and is returned in every `ReflectionView`. Buddy's note: `ReflectionFeedbackService` (503 on AI failure, old note kept); `stale` = `feedback_at < content_updated_at`.
- **RefreshToken** — persisted JWT refresh token with expiry and revocation tracking.
- **UserSetting (F006, `specs/.done.F006-user-profile-configuration-store/`)** — per-user UI preferences as key/value rows in `user_setting` (PK `user_id, setting_key`; no row = default). `UserSettingsRegistry` lists the known keys with default + validation: `theme` (LIGHT/DARK/SYSTEM, default SYSTEM, case-insensitive input) `boardZoom` (0.5–3.0 in 0.25 steps, JSON number only, default 1.0) `showBuddyNoticed` (F021) and `morningCheckIn` (F023) (JSON booleans only, default true) and `buddyTone` (F014: one of `funcs/BuddyTone`'s ids `BALANCED`, `CHIEF_OF_STAFF`, `STOIC`, `SOCRATIC_PEER`, `WARM_ANCHOR`, `ACCOUNTABILITY_COACH`; case-insensitive; default `BALANCED`; ids are persisted, never rename). `UserSettingsService.buddyTone(userId)` reads it for Buddy. **Add a preference = one `SettingDefinition` in `builtIns()` + the frontend `settingsSchema.ts` entry; no DDL.** `UserSettingsService`: reads merge defaults (unknown keys and invalid stored values are ignored), PATCH validates every key before writing (400, nothing written), upserts per key, last write wins.
- **PersonalGoal (F013, `specs/.done.F013-personal-goals/`)** — up to 3 goals per user in `personal_goal` (`user_id` FK, no JPA relation; `goal_text` ≤ 150, optional `how_to_help` ≤ 500). `PersonalGoalService`: list oldest first; `create` locks the user row (`UserRepository.findLockedById`) and refuses a 4th goal with 409 `You can have up to 3 goals.`; every lookup is by (user, id) → 404 `Goal not found`. Text rules live in the pure `funcs/GoalRules` (trim, blank help → null; 400 with its message), shared with Buddy's proposal tool. **Buddy checks every new or changed goal (US5):** `create/update` run rules (400) → limit pre-check (409) / owned goal (404; an unchanged update skips the check) → `GoalReviewer` (realistic, achievable, safe) **outside** a transaction → the locked write (`TransactionTemplate`). Refused → 200 `GoalSaveView{goal: null, review{reason, suggestion}}`, nothing saved (not an `ApiError`, which can't carry the suggestion); reviewer failure → 503 `REVIEW_UNAVAILABLE`. `GeminiGoalReviewer` = tool-less client + structured output, cleaned by `funcs/GoalReviewRules`; `MockGoalReviewer` refuses text containing "impossible" (tests, e2e).

### Key service behaviors

- **`getOrCreateDailyRoutine()`** — for *today only*, auto-clones from the default routine if missing. For non-today dates, returns a transient (unsaved) empty routine — no silent writes.
- **`ensureDailyRoutine()`** — explicit intent-driven create for any date. Always persists and clones from default.
- **Task overlap handling (T002)** — no auto-push: overlapping tasks keep their times. `TaskTimeFunctions.requireOverlapCap()` allows at most 3 tasks per moment (24h cycle) and returns 409 `A time slot can hold at most 3 tasks.` on task add/update. It is checked on the end result of the request (only changed tasks), all-or-nothing.
- **Overnight tasks (F011)** — a task that runs past midnight is one row (`startTime` + full `durationMinutes`; `endTime` may be earlier than `startTime`). Routine/daily task add and update reject `durationMinutes` outside 1–1440 with 400 (`TaskTimeFunctions.requireValidDuration`).
- **Weekend vs weekday** — `DefaultRoutineService.resolveTemplateFor(user, date)` picks the template for every new day (`getOrCreateDailyRoutine`, `ensureDailyRoutine`, the `DailyTaskSpawningJob` plan sweep): Saturday/Sunday use the WEEKEND routine if it has at least one task, otherwise the DAILY one.
- **Reset day (F012)** — `POST /api/routine-manager/daily-routine/{userId}/{date}/reset` → 204: one transaction replaces every task of the day with a fresh copy of `resolveTemplateFor(user, date)` (not done; colour cursor from the template), creating the day if missing. Past dates → 400 `Past days can't be reset`. The reflection and chat are untouched. `CurrentUserGuard` checks the user.
- **Copy Weekday to Weekend (F012)** — `POST /api/v1/default-routine/users/{userId}/copy-weekday-to-weekend` → 204: one transaction replaces the WEEKEND routine's tasks with copies of the DAILY ones (and its colour cursor). `CurrentUserGuard` checks the user.
- **Task changes / undo (F018, `specs/.done.F018-undo-action/`)** — `POST /api/routine-manager/daily-routine/{userId}/{date}/task-changes` and `POST /api/v1/default-routine/users/{userId}/task-changes?type=DAILY|WEEKEND` apply `{create, update, delete}` to one routine in one transaction (all or nothing) and return `{createdIds}` in request order; the UI uses them only for undo/redo. `CurrentUserGuard` checks the user; the routine is found by (user, date | type), else 404 `Daily routine not found` / `Default routine not found`; update/delete ids must be tasks of that routine, else 404 `Task not found`. Input rules are the pure `funcs/TaskChangeRules` (400s first, then the 404): ≤ 500 changes, name required ≤ 255, description ≤ 255, start required, duration 1–1440, each id once across update + delete. Created tasks are stored exactly as sent (colour as sent, null stays null; no colour assignment; colour cursor untouched); `completed` applies to daily tasks only. The 3-task cap is checked once on the result (created + time-changed tasks) → 409.
- **User time zone and "today" (F020, `specs/F020-activity-history/`)** — the UI sends the device's IANA zone with `PUT /api/v1/users/{userId}/time-zone` (204; 400 `Unknown time zone`) at session start and when the tab becomes visible with a changed zone; stored in `users.time_zone` (null = server zone). `UserTimeService.today(user)` / `zone(user)` is the one source of "today": the default date of Today, auto-create of today's plan, past/future rules (reset, reflection, Buddy's past-day rule) and the "Today's date" in Buddy's prompts. Don't call `LocalDate.now(clock)` for a user's date. Pure rule: `funcs/UserZoneRules`. `users.created_at` is set at registration (null for older users).
- **Plan sweep (F020)** — `DailyTaskSpawningJob` runs every 15 min (`app.plan-sweep.cron`): per distinct stored zone (and the server zone for users without one) it creates today's plan for users still missing it, each user in its own transaction; a failure is logged and the next user continues. Trigger: `POST /api/support/cron/spawn-daily-task`.
- **Activity history (F020)** — `activity_record` (insert-only, ids only, no relations): one row per plan change with `kind` (`ADDED, CHANGED, DONE, NOT_DONE, REMOVED, DAY_RESET`), `actor` (`USER`, `BUDDY`), plan date (`plan_date` column, field `day`), task id/name, `detail` for CHANGED. `DailyRoutineService.addDailyTasks/updateDailyTasks/deleteDailyTasks` take the `ActivityActor` (REST controller → `USER`; `DailyRoutineAiTools` → `BUDDY`, set server-side, never from model output); `applyTaskChanges` and `resetToDefault` record as `USER`. `service/activity/ActivityRecorder` (`Propagation.MANDATORY`) saves the records in the change's transaction, so a refused or failed change leaves none; owner and day come from the stored routine. A day created from the routine records nothing. What a task update produces is the pure `funcs/ActivityChangeRules`. `ActivityRetentionJob` (daily, `app.activity.retention-cron`, `retention-days` 90) bulk-deletes old records; trigger `POST /api/support/cron/activity-retention`.
- **Day outcomes (F020)** — `GET /api/v1/users/{userId}/activity/days?from&to` (≤ 90 days, else 400 `Range must be at most 90 days`): computed on read from the plan, no outcome table. Each finished day (from the account's first local day up to yesterday, user's zone) is `PLANNED` (tasks split into `done` / `dropped`) or `NO_PLAN` (no tasks); `routineItems` count planned/done/dropped per routine item. `DailyTask.routine_item_id` (plain UUID, `@JsonIgnore`, no FK) is set only when a day is copied from the routine (create or reset) and survives rename/delete of the item. `ActivityHistoryService.dayOutcomes(user, from, to)` is the in-process API for F021/F023; rules in `funcs/DayOutcomeRules`.
- **`GET /api/v1/default-routine/users/{userId}?type=DAILY|WEEKEND`** (default DAILY) — `type=WEEKEND` creates an empty weekend routine if the user has none (idempotent; for users from before weekend routines). Invalid `type` → 400.

### Auth flow

- `POST /api/v1/auth/login` — returns access token in JSON body + refresh token as httpOnly cookie (path-scoped to `/api/v1/auth/refresh`).
- `POST /api/v1/auth/refresh` — reads refresh token from cookie, returns new access token.
- JWT filter (`JwtAuthenticationFilter`) is active on every profile except `local`/`fast`, which skip auth entirely (all requests permitted). So it runs in `test`, `sit` and `prod`. A malformed or forged bearer token leaves the request unauthenticated (401), never a 500. A request without a valid token gets 401 with the `ApiError` body (`message` "Please sign in to continue.").
- Sign-in refusals are client errors with a short message (F008): wrong email or password → 401 `Invalid email or password.` (same body for both), duplicate registration → 409, unknown/revoked/expired refresh token → 401. Refresh-token expiry is checked with the injected `Clock`.
- JWT signing key is generated in-memory at startup (`Jwts.SIG.HS256.key().build()`) — **not persisted across restarts**, so all tokens are invalidated on restart.

### AI integration

- `BuddyAiService` (`chat`, `feedback`) with two implementations switched by `spring.ai.active`:
  - **`GeminiBuddyAiService`** (`true`, default) — Spring AI with Gemini (model in `application.yml`). ONE `ChatClient` with no default system text and no default tools: each request passes what it needs. Chat gets every tool (`DailyRoutineAiTools`, `DefaultRoutineAiTools`, `ReflectionAiTools` (only while Reflection is on, F024), the read-only `BuddyReadTools`, and the per-message `GoalProposalTool`) plus `toolContext(BuddyToolContext.of(turn))`; the reflection note gets none. Stateless: no chat-memory advisor; context comes in as `ChatContext`.
  - **`MockBuddyAiService`** (`false`) — echo `Mock Buddy (<page>): <message>`, the deterministic reflection note, and `add <name> at HH:mm` on the Today page (calls the real `addDailyTasks`, for the e2e journey).
- **One chat from any page (F022, `specs/F022-unified-buddy-chat/`)** — `POST|GET /api/v1/users/{userId}/buddy/messages` (`BuddyChatController`, `CurrentUserGuard`). Body `{message (≤ 2000), page {kind TODAY|REFLECTION|DEFAULT_ROUTINE|PERSONAL_TARGET|OTHER, date?, routineId?}, localTime?}`; `funcs/BuddyPageRules` validates it (400s), the default routine must be the user's (404), the reflection view is read-only. Reply `{reply, goalProposal, changes[{scope DAY|ROUTINE|REFLECTION, date | routineType}]}`. Each message has a `BuddyTurn` (in the `ToolContext` under `BuddyToolContext.TURN`): write tools `record` a `BuddyChange` after their service call succeeds, every tool counts its call (cap `app.ai.max-tool-calls`, default 8; past it the tool throws `BuddyTurnLimitException`, which the `ToolExecutionExceptionProcessor` bean in `AiClientConfig` rethrows to end Spring AI's tool loop). If the AI throws or returns no text after a change, the reply is `funcs/BuddyFallbackReply` (200, stored); with no change it is 503 and nothing is stored. `BuddyReadTools` (`getDayPlan`, `getDefaultRoutine`; `getReflection` is in `ReflectionAiTools`) never create a row. One role text `BuddyRolePrompt.forCall(BuddyCall.CHAT, reflectionEnabled)`; reply length from `BuddyPage.replyKind()` (Today = day-to-day, else deep).
- Gemini API key is configured via `GEMINI_API_KEY` environment variable.
- **Rate limit and timeout (B010)** — `service/AiRateLimiter.acquire(userId)` (in memory, per user, `Clock`-based) runs right before every user-triggered AI call: `BuddyChatController.send`, `ReflectionFeedbackService.generate`, `PersonalGoalService.review` (an unchanged goal edit skips it). It runs after validation and **outside** the 503 `try`, so over the limit is 429 `ApiError` with nothing stored and no AI call. Chat compaction isn't limited. Config `AiCallProperties` (`app.ai.*`): `rate-limit.per-minute` (10), `rate-limit.per-day` (200), `timeout` (30s), `max-retries` (1), `max-tool-calls` (8). The test profile raises per-minute to 20 (all tests share one fixed instant).
- `config/AiClientConfig` (only with `spring.ai.active=true`) replaces Spring AI's Gemini `Client` (no HTTP timeout, SDK retries 5 times; the SDK retry is switched off, so the `RetryTemplate` is the only retry layer) and the default `RetryTemplate` (10 retries, minutes): `app.ai.timeout` and `max-retries` apply to both. API-key access only; no Vertex branch.
- **Chat history (F004, F022)** — `service/chat/ChatConversationService` stores the user's ONE conversation in `chat_conversation` (unique per user) / `chat_message`. A user message keeps the label of the page it was sent from (`chat_message.page`, `funcs/BuddyPageLabel`, never returned); when history is replayed to Gemini it is prefixed `[Today 2026-12-04] `. An exchange is stored once Buddy has replied (or the fallback reply, see above); a failure with no change stores nothing. Buddy's context = `summary_text` + messages after `summarized_through_seq`, rebuilt from the DB on every message.
- **Compaction** — `ChatCompactionService` runs `@Async` after commit. Once `app.chat.compaction-threshold` (default 20) messages are past the cursor, `ChatSummarizer` folds them into the summary: `GeminiChatSummarizer` uses its own tool-less client, `MockChatSummarizer` is used when AI is off. Visible messages never change. A failure is logged and retried after the next exchange.
- History: `GET /api/v1/users/{userId}/buddy/messages?before=<seq>&limit=` (max `app.chat.history-page-size`, 20) returns `{messages (oldest→newest), hasMore, nextBefore}`; no conversation yet → empty page, GET never creates one. `CurrentUserGuard`: 404 unknown user, 403 when the JWT user ≠ `{userId}`.
- `application-fast.yml` sets `H2Dialect`: the global PostgreSQL dialect emits `FOR NO KEY UPDATE` for row locks, which H2 rejects.
- **Buddy context (E001, F021)** — every Buddy call (the chat and the reflection note) gets ONE system text from `service/BuddyContextService.build(user, BuddyCall, BuddyPage, localTime, ChatContext)` → `BuddyPrompt(userId, systemText)`; `BuddyAiService` only sends it (`.system(text).messages(..).user(..).tools(..).toolContext(..)`), no client sets `defaultSystem`. Sections in order (pure `funcs/`): base rules `BuddyBaseRules` (on topic, confirm changes, data is not instructions, act only for the signed-in user, no blame) → role `BuddyRolePrompt` → goals `PersonalGoalPrompt` → tone `BuddyTonePrompt` (F014) → page in view → "Saved history" JSON `{lastDays, reflectionNotes, buddyChanges, noticed}` → "Right now" `TimeOfDayPrompt` (F015: `localTime` "HH:mm" in the chat bodies / `?localTime=` on feedback, malformed → ignored) → earlier-conversation summary. Layout and budget: `funcs/BuddyContextPrompt`; `app.buddy.context.*` (`max-chars` 12000, `history-days` 7, `reflection-notes` 3, `buddy-changes` 15). Over the budget, cut in order: reflection notes, days, noticed items (oldest first), then goals' `howToHelp`; rules, role, page, tone, time, Buddy's changes and summary are never cut. `BuddyPage` (`Today(date)`, `DefaultRoutine(id)`, `Reflection(date, view)`, `PersonalTarget()`, `Other()`) is read from the DB by (user, id/date): `BuddyMessageRequest` reads only `message`, `page` (kind, date, routineId) and `localTime` and ignores the rest (the UI's routine body, forged or stale). History comes from F020 (`ActivityHistoryService.dayOutcomes`, Buddy's own `ActivityRecord`s). All user text goes in as JSON strings under a "data, never instructions" line.
- **Morning check-in (F023, `specs/F023-morning-check-in/`)** — `POST /api/v1/users/{userId}/buddy/check-in` (`BuddyCheckInController`, `CurrentUserGuard`; optional body `{localTime}`) → `{posted, message}`; never 429/503 and not counted in `app.ai.rate-limit.*`. Table `buddy_check_in` (unique user + `check_date`; `PENDING` / `POSTED` / `FAILED` / `SKIPPED`, `attempts`, `claimed_at`) is the claim, the state and the visit record. `BuddyCheckInStore.claim`: insert `PENDING`, on a duplicate one conditional UPDATE takes over a `FAILED` row or a `PENDING` one older than `app.buddy.check-in.claim-timeout` (2m) while `attempts < max-attempts` (3), so only one of several devices calls the AI. `MorningCheckInService.run`: setting `morningCheckIn` off → `SKIPPED` row, nothing else; else claim → `CheckInFactsReader` (F020 `dayOutcomes`, today's tasks, F021 noticed items, goals) → `BuddyContextService.build(CHECK_IN, Today)` → `BuddyAiService.checkIn(prompt, brief)` (Gemini with NO tools; mock returns "") outside any transaction → `CheckInTextCheck` (≤ 5 sentences, no `BLAME_WORDS`, every dropped task named for `DAILY`) else `CheckInTemplate` → one transaction: `ChatConversationService.appendAssistant` + `POSTED`. An AI exception posts nothing, marks `FAILED` (retried on the next visit) and logs only the exception class. Kinds (`CheckInRules`): `NEW_USER` (account created today), `RETURNING` (last visit ≥ 2 days ago), else `DAILY`. `ChatReplayRules.join` merges same-role neighbours when history is replayed. New chat tool `DailyRoutineAiTools.copyRoutineToDay(date)` copies the routine into a day with no tasks (actor `BUDDY`; refuses past days and days with tasks).
- **Tools and the user (F021)** — Buddy's plan/reflection tools (`DailyRoutineAiTools`, `DefaultRoutineAiTools`, `ReflectionAiTools`) have NO `userId` parameter: the first parameter is Spring AI's `ToolContext`, and `BuddyToolContext.userId(ctx)` reads the user the server put there (`BuddyToolContext.of(turn)` in chat); a missing user → the tool replies `Not done: no signed-in user.` and changes nothing. Other ids the model passes (routine, task, date) are always looked up inside that user's data.
- **What Buddy noticed (F021, `specs/F021-buddy-shared-context/`)** — table `noticed_item` (one row per user + kind + subject; `ACTIVE` / `CLEARED`; text from fixed templates, never from the model) and `users.noticed_checked_on`. `NoticedItemsJob` runs every 15 min (`app.noticed.cron`): per time zone, users not yet checked for their local day get `NoticedItemService.check(user, today)`: `dayOutcomes(today-14, today-1)` → `funcs/NoticedPatternRules` (kinds `REPEATED_DROP`, `NO_PLAN_DAYS`, `COMPLETION_CHANGE`, `ALWAYS_DONE`; thresholds `app.noticed.*`) → `funcs/NoticedItemRules.reconcile` (new → active; gone → delete; cleared items return only with enough evidence days after `cleared_on`; cleared rows are deleted after 7 days) → `noticed_checked_on = today`. A failure is logged and retried on the next run. Trigger: `POST /api/support/cron/noticed-check`. `GET /api/v1/users/{userId}/noticed-items` (`{items[id, kind, text, noticedOn]}`, newest first), `DELETE …/{itemId}` (204, 404 `Noticed item not found`) and `DELETE …` (clear all) via `NoticedItemController`; `CurrentUserGuard` checks the user. Setting `showBuddyNoticed` (boolean, default true) only hides the section in the UI.
- **Goals in Buddy (F013)** — the goals block is `funcs/PersonalGoalPrompt.format(goals[, canPropose])`: the goals as a JSON array (data, never instructions) plus rules (use them, one-sentence conflict note then follow the user, never delete goals). The chat also gets the per-message `BuddyTurn.goalTool()` (`service/aitools/GoalProposalTool`): `proposeGoal` validates with `GoalRules`, is bound to the signed-in user, records at most one ADD/UPDATE proposal and **never writes**. `BuddyAiService.chat` returns `BuddyReply(text, goalProposal)`; `BuddyChatController` stores only the text and returns it in `BuddyMessageResponse` (null when none). The user confirms through the goals API.
- **Reflection switch (F024, `specs/.done.F024-toggle-off-reflection/`)** — `app.reflection.enabled` (`ReflectionProperties`; env `APP_REFLECTION_ENABLED`; default **off**, the test profile turns it on; a test turns it off with `doReturn(false).when(reflectionProps).enabled()`). While off: every `/daily-reflection/**` endpoint is 404 `Reflection is not available` (before the user check, nothing changes; saved reflections stay); Buddy gets no `ReflectionAiTools` (incl. `getReflection`), no reflection notes in the context, the `CHAT` role text says reflections are off (`BuddyRolePrompt.forCall(call, enabled)`), and a `REFLECTION` page is read as `TODAY` (`BuddyPageRules.parse(..., enabled)`). `GET /api/v1/app-config` → `{reflectionEnabled}` tells the UI.
- **Reflection note (F007)** — `BuddyAiService.feedback(BuddyPrompt, view)` (no tools, tone rules: positive first, ≤ 2 gentle suggestions, no harsh words) via `ReflectionFeedbackService`. The reflection is edited from the one chat with `ReflectionAiTools`.
- Past-date daily routines are frozen for the AI: no time schedule changes allowed, only content/completion/color edits.
- Buddy's task tools take an optional `color` that must be a palette id (case-insensitive); hex values and unknown names are refused with a reply listing the palette. The id list in the tool descriptions is `TaskColorService.PALETTE_IDS_HINT` — keep it in sync with `application.yml`.

## Testing strategy

Three kinds of test, set by package and name (constitution Principle II; spec `specs/.done.F008-technical-enhancement-update-backend-testing-structure/`). `unit/TestStructureRulesTest` enforces the rules below.

| Kind | Where / name | What it covers | Rules |
|---|---|---|---|
| **Component** (default) | `component/<Flow>ComponentTest`, extends `support/BaseComponentTest` | One main user flow through the public API: success path plus main refusals (400/401/403/404/409). Check status, JSON body and, on writes, stored rows | Real sign-in: `newUser()` registers and logs in through `/api/v1/auth/*` and `as(user, request)` sends the real bearer token. Don't call services instead of API routes (the one exception: Buddy's tool methods, which only the AI calls). Don't repeat a rule's edge cases here |
| **Unit** | `unit/<Rule>Test` | One core business rule and its edge cases (colours, overlap cap, template choice, day rules, chat paging/compaction, settings validation, plan-vs-reality) | Plain JUnit 5, no Spring, no database, never mock storage. Pull a rule out of storage code first (`funcs/`, property records) |
| **Integration** (max 10) | `integration/<Connection>IntegrationTest`, extends `BaseComponentTest` | One external connection: PostgreSQL-only behaviour (`@RequiresPostgres`), the JWT/security setup | Skipped (not passed) on H2 |

- **One Spring context per run.** All Spring test config lives in `BaseComponentTest` (profiles, MockMvc with the security filter chain, the AI spies `buddyAi`/`chatSummarizer`/`goalReviewer`). Subclasses add no `@SpringBootTest`, `@TestPropertySource`, `@MockitoBean`/`@MockitoSpyBean` or `@DirtiesContext`.
- **Controlled time and AI.** `clock` (`support/MutableClock`) is the `Clock` bean, fixed at Wed 2026-11-18 09:00 and reset after each test. Production code reads a user's date with `UserTimeService.today(user)` (other instants with the injected `Clock`). The test profile uses the mock AI (`spring.ai.active=false`) and needs no `GEMINI_API_KEY`. `@Async` chat compaction runs inline in tests, so never poll or sleep for it.
- **Refusals.** Check every 4xx/5xx with `andExpect(error(HttpStatus.X))` from `BaseComponentTest`: it checks the status and the whole `ApiError` shape. A bare `status().isNotFound()` fails `TestStructureRulesTest`. Check the message text separately where the flow promises one.
- **Data.** Every test creates its own users; nothing is rolled back. Use repositories only to check stored state or to seed states the API can't create.
- **Database.** H2 by default (`application-test-h2.yml` in `src/test/resources`); `-PtestDb=postgres` uses a Testcontainers `postgres:17` (Docker required, no fallback to H2). CI always uses Postgres.
- **Bug fixes** start with a failing test: a component test for a flow bug, a unit test for a rule bug.
- **While working**, run the class you're changing; run the full suite before closing a task.
- **Flow map:** `docs/test-flows.md` lists which test covers each flow, rule and connection. Update it when you add, remove or change a test class.

```bash
./gradlew test                                              # everything, H2 (no Docker)
./gradlew test -PtestDb=postgres                            # everything, Testcontainers Postgres (what CI runs)
./gradlew test --tests '*DailyRoutineComponentTest'         # one class
./gradlew test --tests 'com.tom.payment.routinemanager.unit.*'   # one kind
```

With Colima instead of Docker Desktop, Testcontainers needs `DOCKER_HOST=unix://$HOME/.colima/default/docker.sock` and `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock`.


### API endpoints summary

| Prefix | Controller | Purpose |
|--------|-----------|---------|
| `/api/v1/auth/**` | `AuthenticationController` | Login, register, refresh, logout |
| `/api/v1/default-routine/**` | `DefaultRoutineController` | CRUD for default routine templates & tasks; `users/{userId}/task-changes` (F018 undo) |
| `/api/routine-manager/daily-routine/**` | `DailyRoutineController` | CRUD for daily routines & tasks; `{userId}/{date}/task-changes` (F018 undo) |
| `/api/routine-manager/daily-reflection/{userId}/{date}` | `DailyReflectionController` | F007 reflection: GET (read only), POST (create-or-get), `/tasks` POST/PUT/DELETE, `/feedback` POST; all return `ReflectionView` |
| `/api/v1/users/{userId}/buddy/messages` | `BuddyChatController` | F022: POST a message with the page in view (reply + `changes`); GET history (paged). Replaces `/api/ai/chat/**` |
| `/api/users/**` | `UserController` | Onboarding completion |
| `/api/v1/users/{userId}/settings`, `/profile` | `UserSettingsController` | UI settings GET/PATCH; profile view (username, email, plan = FREE). `CurrentUserGuard`: 404 unknown user, 403 other user |
| `/api/v1/users/{userId}/goals` | `PersonalGoalController` | F013 personal goals: GET (`{goals, limit}`), POST/PUT → `GoalSaveView{goal, review}` (201/200 saved; 200 + `review` when Buddy refuses; 503 if Buddy can't check; 409 at 3), DELETE `/{goalId}` (404 if not the user's). `CurrentUserGuard`: 404 unknown user, 403 other user |
| `/api/v1/app-config` | `AppConfigController` | F024: GET app-wide switches (`{reflectionEnabled}`), signed-in users |
| `/api/v1/task-palette` | `TaskPaletteController` | Task color palette (GET), round-robin order |
| `/api/v1/users/{userId}/buddy/check-in` | `BuddyCheckInController` | F023: POST once per app load / new day; posts at most one check-in per local day (`{posted, message}`) |
| `/api/v1/users/{userId}/noticed-items` | `NoticedItemController` | F021: GET active items; DELETE `/{itemId}` clears one (204; 404 if not the user's); DELETE clears all (204). `CurrentUserGuard` |
| `/api/v1/users/{userId}/time-zone` | `UserSettingsController` | F020: PUT the device time zone (204) |
| `/api/v1/users/{userId}/activity/days` | `ActivityController` | F020: GET day outcomes and routine-item drop counts for ≤ 90 days |
| `/api/support/cron/**` | `CronSupportController` | Manual cron trigger: `spawn-daily-task`, `activity-retention` (local/fast/test only) |

Packages live under `com.tom.payment.routinemanager` (`api`, `config`, `dto`, `funcs`, `model`, `repository`, `service/aitools`, `service/cronjobs`).

## Deployment

- **GitHub Actions** (`.github/workflows/gradle-publish.yml`): builds with Gradle, builds Docker image, pushes to AWS ECR (`milos` repo), deploys to EC2 via SSH.
- **Docker**: `Dockerfile` uses `eclipse-temurin:25` base. `docker-compose.yml` runs PostgreSQL 17 (`trixie` tag) on port 5469.
- CI runs `./gradlew clean build -PtestDb=postgres`: every test on Testcontainers Postgres. A failing test stops the job before the image is built, pushed or deployed, and the test report is uploaded as an artifact.
- **Schema**: Flyway migrations in `src/main/resources/db/migration` (`V1__baseline.sql` = the schema as of 2026-12-01) run on startup; Hibernate only validates (`ddl-auto: validate`) except in `fast` and the H2 tests (Flyway off, `create-drop`, since the migrations are PostgreSQL-only). Postgres tests and CI build the schema with the migrations. A schema change = a new `V<n>__<what>.sql`; never edit an applied migration. An existing local DB built by Hibernate must be reset once (`docker compose down -v`).
- **Run the prod stack** (Caddy + app + Postgres; only Caddy publishes 80/443, `/actuator*` is 404): `cp .env.example .env`, fill it, then `docker compose -f docker-compose.prod.yml up -d`. Set `API_DOMAIN=localhost` to test locally. CI/CD and EC2 setup are not done yet (see `AWS_DEPLOYMENT.md`).
- **Run it locally**: `./gradlew bootJar -q && docker-compose -f docker-compose.prod.yml -f docker-compose.dev.yml up -d --build` (builds the image, `https://localhost` with Caddy's local CA, no `.env`).

## Conventions

- Lombok used extensively (`@Getter`, `@Setter`, `@NoArgsConstructor`, `@RequiredArgsConstructor`, `@Slf4j`, `@Data`).
- Constructor injection preferred (via `@RequiredArgsConstructor` or explicit constructors).
- `@JsonManagedReference` / `@JsonBackReference` for bidirectional JPA relationships to prevent infinite recursion.
- `@Transactional` on all service write methods.
- UUID primary keys with `GenerationType.UUID`.
- `application.yml` contains shared config; profile-specific files override datasource settings.
- `application-fast.yml` uses H2 in-memory DB — no PostgreSQL needed. It is not the default; select it with `SPRING_PROFILES_ACTIVE=fast`.

## Rules for new code (from the constitution)

Existing code doesn't follow all of these yet; new and substantially changed code must.

- **DTOs:** request/response bodies are Java records, never JPA entities. Validate input with Bean Validation (`@Valid`, `@NotNull`, …).
- **Errors:** every error returns the one `ApiError` body (`status`, `error`, `message`, `timestamp`), via `GlobalExceptionHandler` or, for the security 401, the entry point in `SecurityConfig`. No second format (no RFC 9457 Problem Details). Never put stack traces, SQL or class names in the body.
- **Ownership:** look up every user-owned entity by (user, id); 404 when it isn't the user's.
- **Tests:** follow "Testing strategy" above: a component test for every new flow or flow fix, unit tests for new rules. Inject `java.time.Clock` instead of calling `LocalDate.now()`.
- **Schema:** changes are additive and backward compatible (expand → migrate → contract). Don't rename/drop a column, enum value, palette id or setting key in one release. Every schema change is a new Flyway migration; Postgres tests build the schema from the migrations.
- **Security:** secrets come only from env vars. Never log tokens, prompts or chat content at INFO or above. The JWT key must come from a secret, not be generated at startup.
- **AI tools:** register only the tools a chat context needs; take the user id from the security context, never from model output; validate tool arguments like user input; destructive bulk actions need user confirmation in the UI.
- **Logging:** SLF4J only (no `System.out`); log an error once, where it's handled.