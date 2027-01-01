# Backend test flows

This map shows which test covers each user flow, business rule and external connection. The rules for writing tests are in `CLAUDE.md` → "Testing strategy" and constitution Principle II.

- **Last verified:** 2027-01-01, branch `feat/F047-forgot-password` (F047). 551 tests on H2 (7 Postgres-only skipped) and on Postgres, none failed. Before: 2026-12-31, branch `feat/F045-remake-onboarding` (F045). 540 tests on H2, 7 Postgres-only skipped, none failed. Before: 2026-12-31, branch `fix/B021-routine-owner` (B021). 529 tests on H2, 7 Postgres-only skipped, none failed. Before: 2026-11-30, branch `feat/F023-morning-check-in` (F023). 400 tests on Postgres (`-PtestDb=postgres`), all passing. Before: 2026-11-30, branch `feat/F021-buddy-shared-context` (F021), 334 tests. Before: 2026-11-30, branch `feat/F020-activity-history` (F020). 295 tests on Postgres (`-PtestDb=postgres`), all passing; on H2 the 2 Postgres-only tests are skipped. Earlier: 2026-11-29, `feat/F018-undo-action` (F018), 263 tests; 2026-11-24, `feat/E001-personal-target` (F013), 178 tests; 2026-11-23, `feat/F008-backend-testing-structure`, 136 tests: 76 component, 53 unit, 7 integration. One Spring context per run. About 24 s on H2 and 26 s on Postgres (full `./gradlew test`).
- **Keep it current:** update this file when you add, remove or change a test class.

## 1. How a component test runs

```mermaid
flowchart TD
    A["One Spring context per run<br/>(profiles test + test-h2 | test-postgres)"] --> B["newUser(): POST /api/v1/auth/register + /verify-email<br/>→ TestUser with a real access token"]
    B --> C["as(user, request): MockMvc call with Bearer token<br/>through the real security filter chain + JWT filter"]
    C --> D["Assert HTTP status + JSON body"]
    D --> E["On writes: assert stored rows via a repository"]
    E --> F["@AfterEach: clock reset; AI spies reset"]
    G["Controlled: MutableClock (Wed 2026-11-18 09:00),<br/>mock AI (spied), @Async run inline"] -.-> C
```

| Run | Command | Database |
|---|---|---|
| Local (default) | `./gradlew test` | H2 in memory; `@RequiresPostgres` tests are skipped |
| Like CI | `./gradlew test -PtestDb=postgres` | Testcontainers `postgres:17` (Docker needed) |
| One class | `./gradlew test --tests '*SignInComponentTest'` | either |

Every refusal check uses `error(HttpStatus.X)`, which also checks the `ApiError` body shape (`status`, `error`, `message`, `timestamp`). `TestStructureRulesTest` fails on a bare status check.

## 2. Main user flows → component tests

| Flow | Test class | Tests | Success path | Refusals covered |
|---|---|---|---|---|
| Sign up, sign in, keep the session, sign out | `SignInComponentTest` | 17 | register 201; login 200 with token and HttpOnly refresh cookie; several sign-ins in one second each get their own; refresh 200; logout clears the cookie (path `/api/v1/auth`) and ends that session only, also 200 with an expired or unknown token; `POST /api/support/cron/expired-sessions` removes expired sessions only | wrong email/password → 401 (same body); duplicate email → 409; refresh with no, unknown, revoked, signed-out or expired token → 401 |
| Verify the email with a code (F043) | `EmailVerificationComponentTest` | 12 | sign-up mails one code (not in any answer, stored hashed); the code verifies and signs in; a new code replaces the old; sign-up again before verifying replaces name and password; a mail failure keeps the account | sign-in unverified → 403; wrong, missing, expired (15 min) or used-up (5 tries, counted across refusals) code → 400; a second code within 60 s or an 11th in 24 h → 429; wrong or missing password, unknown email → 401; malformed email → 400; missing, blank or under-8-character password → 400 with no account made or replaced; password over 72 bytes → 400; verified email → 409 |
| Reset a forgotten password (F047) | `PasswordResetComponentTest` | 9 | the emailed code (stored hashed) gives a key, the key changes the password once, ends every session of that user only and mails a notice; the reset verifies an unverified email; a refused password keeps the key | unknown email → the same 204 and 400 as a known one, no mail; over a send limit → 204, nothing sent; wrong, missing, expired (5 min), used, used-up, replaced or another user's code → 400; wrong, expired, used or another user's key → 400; short or too long password → 400 |
| Onboarding: one empty daily routine | `OnboardingComponentTest` | 5 | registration creates only "Daily Routine"; the first `type=WEEKEND` read creates an empty one and later reads return it; `type` defaults to DAILY | `type=FOO` → 400; no token → 401 |
| Onboarding status after sign-in (bug-0006) | `OnboardingStatusComponentTest` | 3 | GET reads `onboardCompleted` (false), POST marks it done, GET returns true; runs with open-in-view off like prod | another user's id → 403; unknown user → 404 |
| Edit the daily routine | `DefaultRoutineComponentTest` | 13 | add tasks (end times computed); overlapping tasks keep their times; rename; delete; replace routine; overnight task stays one task; copy-weekday-to-weekend replaces the Weekend tasks (an empty daily routine empties it) | unknown colour → 400 with nothing stored; 4th task at one moment → 409 with nothing stored; duration outside 1–1440 → 400; another user's copy → 403; no token → 401 |
| A day from the template, and daily tasks | `DailyRoutineComponentTest` | 18 | today copied and stored; other days read without being created; a Saturday created from and reset to the daily routine, stored weekend tasks kept; add / complete / rename / delete; a batch update valid only as a whole is stored; overnight task stays one task, also when copied from the template; Reset day replaces the day with the template (missing future day created, reflection kept); legacy PUT sets and clears a category (`null`), another user's category → 400 (legacy create too) | Buddy can't add to or reschedule a past day; reset of a past day → 400 with the day unchanged; batch leaving 4 tasks at one moment → 409 and no task changed; another user's reset → 403; duration outside 1–1440 → 400; no token → 401 |
| Undo/redo: apply task changes (F018) | `TaskChangesComponentTest` | 12 | daily create + update + delete in one request with exact fields; update keeps colour/overlay/done when not sent; empty request changes nothing; Weekend changes stored as sent (null colour stays, `completed` ignored, colour cursor unchanged); category set, replaced and cleared by `null`; another user's category → 400 with nothing stored; daily routine category copied to Weekend | 4th task at one moment → 409 and the whole request (with its delete) rolled back; another user's `{userId}` → 403; another user's task id → 404; a day with no saved plan → 404; duration 0, unknown colour, same id in update and delete → 400 with nothing changed; a daily routine task sent to the Weekend routine → 404 |
| Only the owner reads and changes routines and tasks (B021) | `RoutineOwnershipComponentTest` | 6 | deleting twice is harmless; an id sent in a create or replace body makes a new row and leaves the existing one as it was | another user's user, routine or task id on each legacy endpoint → 403 with nothing changed; unknown or missing id → 404; a batch mixing own and foreign task ids → 403, nothing changed on either side |
| The day follows the user's clock (F020) | `TimeZoneComponentTest` | 5 | PUT time zone stored (same zone again → 204, no write); with a zone 14 h ahead, Today without a date is the local date with the routine's tasks and reflecting on it works | blank / unknown / 65-char zone or empty body → 400 `Unknown time zone`, stored zone kept; another user 403; unknown user 404; no token 401; reset of the local yesterday → 400; reflection on the local tomorrow → 400 |
| Plan sweep per time zone (F020) | `PlanSweepComponentTest` | 2 | `POST /api/support/cron/spawn-daily-task` creates each user's plan for their own local date (zone ahead, zone behind, no zone) with the routine's tasks; a second run adds nothing; a user still in onboarding is skipped, so today copies the finished routine | — |
| Every plan change is recorded (F020) | `ActivityHistoryComponentTest` | 6 | REST add / done / not done / time change / delete, undo step (delete + update + create) and reset day each store one record with actor `USER`, the plan's day and the task name; a no-op update stores none; Buddy's add, update and delete store `BUDDY` records; `POST /api/support/cron/activity-retention` removes records older than 90 days only | 4th task in one slot → 409 and invalid duration → 400 leave no record |
| Day outcomes and drop counts (F020) | `DayOutcomesComponentTest` | 2 | 7 simulated days: one `NO_PLAN`, "Run 6:00" dropped 3 times with the day's name after the routine item is renamed; a removed task is not a drop; reset copies stay linked to the routine item; marking a past task done updates the counts | `from > to`, missing param, 91 days → 400; another user 403; no token 401 |
| Task colours | `TaskColorComponentTest` | 8 | auto colour + `nextColor`; chosen colour stored; update without colour keeps it; delete doesn't rewind; new day copies colours and cursor; midnight spawn copies colours; palette order; Buddy sets palette names | unknown colour → 400 on create and update; Buddy refuses hex and unknown names |
| Account settings and profile | `UserSettingsComponentTest` | 12 | defaults; PATCH stored and marked customized; partial PATCH; profile without secrets; corrupt or unknown stored rows ignored; Buddy tone (F014) defaults to `BALANCED` and is stored upper-case | invalid PATCH → 400 with nothing written; unknown user 404; another user 403; no token 401 |
| One Buddy chat from any page (F022) | `BuddyChatComponentTest` | 9 | messages from Today, Personal Target and Other share one conversation and page back with no gaps; GET creates nothing; the prompt holds the saved data of the page in view (task lines with category name, B019) and the replayed history names each message's page | blank / over 2000 chars / missing page, date or routine id / future reflection → 400; another user's routine 404; other user 403; unknown user 404; no token 401; AI failure → 503 with nothing stored |
| Buddy acts from any page (F022) | `BuddyActionsComponentTest` | 10 | routine, day (F020 actor `BUDDY`) and reflection changes from another page return `changes`; read tools create nothing; read and default-routine update/delete tools work with no open transaction (B019); the mock adds `add <name> at HH:mm` | past-day add refused, no change; 9th tool call refused |
| Buddy's morning check-in (F023) | `MorningCheckInComponentTest` | 16 | first visit posts one message naming every dropped task, praising the done one and giving today's first tasks; second call posts nothing and makes no AI call; an accepted AI text is stored as is, a refused one (blame word, 6 sentences, missing name) is replaced by the template; tone and evening time reach the prompt; the user can reply and Buddy remembers it; the day is the user's local day; 8 parallel calls → one post, one AI call (H2 and Postgres); AI failure is silent and the next call retries, 3 failures stop the AI calls; fresh claim blocks, stale claim is taken over; not counted in the message limits; setting off → `SKIPPED`, no AI call; back after 4 days → welcome back without missed days; skipped day counts as a visit; new user → welcome | no token 401, other user 403, unknown user 404 |
| Copy the routine into an empty day (F023) | `CopyRoutineComponentTest` | 5 | no plan → the check-in offers copying; `copyRoutineToDay` fills the day, `changes` DAY, F020 record `DAY_RESET` actor `BUDDY`, counts toward the tool cap; copied task keeps the routine item's category | a day with tasks → `Not done: <date> already has tasks.`; a past day refused; nothing changes |
| Buddy fails after a change (F022) | `BuddyPartialFailureComponentTest` | 3 | AI throws or returns blank after a change → 200 listing the changes, stored and remembered in the next prompt | no change → 503, nothing stored |
| Chat compaction | `ChatCompactionComponentTest` | 2 | at 20 messages the context is summarised; visible history unchanged; summary never returned | summariser failure: chat keeps working and compaction retries |
| Buddy checks a goal before it is saved (F013 US5) | `GoalReviewComponentTest` | 4 | a refused create returns `review` (reason, suggestion) and stores nothing; the suggestion is then saved; a refused update leaves the goal as it was; an unchanged update isn't reviewed | reviewer failure → 503, nothing stored; invalid text (400) and a full list (409) never reach the reviewer |
| Task categories (F026) | `TaskCategoryComponentTest` | 9 | 5 defaults (with colours) for a new user; create (colour auto or chosen), rename, recolour (null keeps); delete leaves tasks uncategorised; Buddy tools (add, update) set a category by name (case-insensitive); update without it keeps the stored one; Buddy changes a routine task's category and read tools show category names (B019); unknown name → refusal text, nothing written | blank / >40 name, >300 text, 31st, unknown or hex colour → 400; duplicate name (any case) → 409; another user's category → 404; other user 403 |
| A to-do list (F030) | `TodoComponentTest` | 9 | create by title only (trimmed), list newest first with `limit` 500; replace every field and reorder steps; tick / untick / delete; done pages of 50; a list of 500 takes as many statements as a list of 2; category delete leaves to-dos uncategorised | blank title, unknown priority, another user's category, unreadable date (no class names), missing `done` → 400; another user's to-do 404; their path 403; 501st open to-do on create and reopen → 409 |
| A to-do on the timeline (F030) | `TodoScheduleComponentTest` | 9 | schedule today (plan created) and move to a planned day; unschedule; done state follows from block update, task-changes and tick; delete / undo / redo / reset day; a passed unticked block is never done; past blocks are only unlinked; deleting the to-do keeps the block | past day 400; unplanned day, full slot, done to-do, reopen from the block at the cap → 409; stale, foreign or duplicate `todoId` → ordinary task; `todoId` ignored on add and update |
| Buddy manages to-dos (F030) | `BuddyTodoComponentTest` | 5 | add, list, partial update and `clearFields`; schedule, move, tick, unschedule record `TODO` and every touched day; a deletion is only proposed and reaches `todoDeletion` | bad item or id in a batch, unknown category, another user's to-do, past or unplanned day, no user → nothing changes; tool-call cap |
| Personal goals (F013) | `PersonalGoalComponentTest` | 7 | create (trimmed, stored), list oldest first with `limit` 3, update both texts, delete | 4th goal → 409; blank or 151-char goal → 400 with nothing stored; another user's goal id → 404; another user's path → 403; unknown user 404; no token 401 |
| Buddy proposes a goal change (F013) | `GoalProposalComponentTest` | 6 | `proposeGoal` records ADD or UPDATE (current goal from the DB, blank help keeps it) and writes nothing; the chat reply carries `goalProposal`, history stores only the text; no proposal → `goalProposal: null` | 4th add, unknown/foreign/malformed goal id, invalid text, a second proposal in one reply → refused with a reason, nothing recorded |
| AI rate limit (B010) | `AiRateLimitComponentTest` | 2 | the test profile allows 20 AI calls a minute per user | the 21st chat message → 429 with the AI not called and nothing stored; a goal save over the limit → 429; another user is unaffected |
| Limits per client address (B021) | `AddressRateLimitComponentTest` | 3 | another address is unaffected; password checks work again after 15 minutes; malformed sign-ups don't count | the 11th sign-in, verification or new-code request from one address in 15 minutes → 429; the 6th sign-up in a day → 429; the 11th password reset call in 15 minutes → 429, counted apart (F047) |
| Every Buddy call gets the same context (F021, E001) | `SharedContextComponentTest` | 5 | yesterday's drops in the prompt of all 5 calls with the base rules and today's date; only Buddy changes of the last 7 days, the newest 3 notes and active noticed items; forged `dailyRoutine` / stale routine body never used; new user has no days, Balanced tone, no goals; goals, tone, time of day, reply length and the proposal rule per call | — |
| Prompt injection and tool binding (F021, SC-004) | `PromptInjectionComponentTest` | 3 | 10 injection texts in a goal, a note, a task name and a chat message stay inside JSON strings with no extra section; an obeying model calling every write tool with another user's ids is refused and that user's data is unchanged; today chat is told to stay on topic | tools with no signed-in user reply `Not done: no signed-in user.` and change nothing |
| Usage events (F025) | `AppEventsComponentTest` | 5 | `POST /api/v1/users/{id}/events` → 204: each kind stored once with the user's local date and time; `APP_OPENED` within 30 min skipped (other kinds not), stored again after; the retention job removes events older than 90 days only | unknown or missing kind → 400; another user 403 |
| Usage analytics: figures of the last 7 / 30 finished days (F025) | `AnalyticsComponentTest` | 5 | 7 days with 3 drops: done / dropped, rate 79, per-item drops and always-done, app-use days (distinct `APP_OPENED` local days in range); 30 days on a week-old account holds 7; `categoryTotals` and per-day `categories`: done minutes per category, uncategorised, sorted | `days=14` → 400; another user 403 |
| What Buddy noticed (F021) | `NoticedItemsComponentTest` | 8 | `POST /api/support/cron/noticed-check`: drop item once per local day (second run changes nothing), gone when the habit returns, no-plan days, own local day per zone, new user none; list newest first, clear one / all hides it from the view and Buddy; cleared item stays gone for a week and returns after 3 new drops; 3 `BUDDY_UNDONE` events in a week add the "I'll ask before changing your plan." item (2 do not) | another user's item 404 `Noticed item not found`; bad id 400; other user 403, unknown user 404, no token 401 |
| Buddy calls carry the user's local time (F015) | `LocalTimeComponentTest` | 4 | `localTime` "HH:mm" in the chat body and on `/feedback?localTime=` reaches the AI layer | missing or malformed time → ignored (null), the chat still works |
| Daily reflection | `ReflectionComponentTest` | 15 | plan copied once; reading creates nothing; reality and plan are independent; Buddy's note and staleness | future date → 400; validation → 400; edits before creation → 404; another user's task → 404; unknown user 404; AI note failure → 503 keeping the old note; no token → 401 |
| Reflection switched off (F024) | `ReflectionDisabledComponentTest` | 2 | every reflection endpoint → 404 and saved reflection kept; a REFLECTION page is read as Today | |
| App config (F024) | `AppConfigComponentTest` | 3 | `reflectionEnabled` on and off | no token → 401 |

Today is Wednesday 2026-11-18 in every component test (`clock`). Move it with `clock.setToday(...)` or `clock.advance(...)`.

## 3. Core business rules → unit tests

| Rule | Code | Test | Tests |
|---|---|---|---|
| Colour round-robin, preselection, same-name sharing, validation | `service/TaskColorService` | `TaskColorServiceTest` | 8 |
| Correlation id: accept/replace header, MDC set and cleared | `config/CorrelationIdFilter` | `CorrelationIdFilterTest` | 2 |
| MDC carried to @Async tasks; fresh `job-` id per scheduled run | `config/LoggingConfig` | `LoggingConfigTest` | 2 |
| At most 3 tasks per moment on a 24h cycle, only changed tasks checked (template and daily) | `funcs/TaskTimeFunctions` | `TaskTimeFunctionsTest` | 8 |
| Apply-task-changes input: ≤ 500 changes, name required ≤ 255, description ≤ 255, start required, duration 1–1440, ids on update/delete, each id once; 400s before the 404 for ids outside the routine | `funcs/TaskChangeRules` | `TaskChangeRulesTest` | 11 |
| User zone: parse, fallback to server zone, local "today" (F020) | `funcs/UserZoneRules` | `UserZoneRulesTest` | 4 |
| Which records an update produces: CHANGED detail, DONE / NOT_DONE, no change, 255 limit (F020; untouched writes none, F025) | `funcs/ActivityChangeRules` | `ActivityChangeRulesTest` | 8 |
| Day outcome: done / dropped, no plan, range clipping, per-item counts and order (F020; untouched = done, F025) | `funcs/DayOutcomeRules` | `DayOutcomeRulesTest` | 8 |
| Past / future day | `funcs/DayRules` | `DayRulesTest` | 4 |
| History page size; compaction due | `config/ChatHistoryProperties` | `ChatHistoryPropertiesTest` | 4 |
| AI calls per minute and per day per user, and per day for all users; a refused call counts nowhere (B010, B021) | `service/AiRateLimiter` | `AiRateLimiterTest` | 6 |
| Access-token key from `JWT_SECRET`: same secret accepts, another refuses; short refused; missing stops prod (B021) | `config/JwtSigningKey` | `JwtSigningKeyTest` | 4 |
| Prod mail through Resend: bearer key and message posted; refusal carries no address; blank key stops the start (T010) | `config/ResendMailSender` | `ResendMailSenderTest` | 3 |
| Calls per key over a sliding window; idle keys dropped (B021) | `service/SlidingWindow` | `SlidingWindowTest` | 3 |
| Plan-vs-reality grouping | `service/reflection/ReflectionComparisonService` | `ReflectionComparisonServiceTest` | 6 |
| Settings values, defaults, adding a preference (incl. `buddyTone`, F014; `showBuddyNoticed`, F021; `morningCheckIn`, F023) | `service/UserSettingsRegistry` | `UserSettingsRegistryTest` | 23 |
| Tone block in Buddy's prompt: style line per tone, rules every tone keeps (F014) | `funcs/BuddyTonePrompt`, `funcs/BuddyTone` | `BuddyTonePromptTest` | 8 |
| To-do input: trimming, lengths, priority, duration, steps (F030) | `funcs/TodoRules` | `TodoRulesTest` | 3 |
| Goal text: required, trimmed, 150 / 500 characters | `funcs/GoalRules` | `GoalRulesTest` | 5 |
| Buddy's goal review is cleaned: short, never-empty reason; only a valid suggestion is kept | `funcs/GoalReviewRules` | `GoalReviewRulesTest` | 4 |
| Part of the day (05/12/17 boundaries) and strict `HH:mm` parsing (F015) | `funcs/TimeOfDay` | `TimeOfDayTest` | 18 |
| "Right now" block: window style, keep the tone, length rule per kind of chat (F015) | `funcs/TimeOfDayPrompt`, `funcs/ChatKind` | `TimeOfDayPromptTest` | 3 |
| Goals block in Buddy's prompt: JSON data, rules, no-goals text, proposal rule, brief variant | `funcs/PersonalGoalPrompt` | `PersonalGoalPromptTest` | 5 |
| Buddy's system text: section order, JSON-escaped data, budget cuts in order incl. habits and categories (F021, F025, F026) | `funcs/BuddyContextPrompt` | `BuddyContextPromptTest` | 8 |
| Tools have no `userId` input; the user comes only from the tool context and fails closed (F021); add/update descriptions mention category (B019) | `service/aitools/*`, `BuddyToolContext` | `BuddyToolSchemaTest` | 3 |
| Which pages a Buddy message may name and which fields each needs (F022) | `funcs/BuddyPageRules` | `BuddyPageRulesTest` | 6 |
| Buddy role text and tools while Reflection is off (F024) | `funcs/BuddyRolePrompt`, `service/GeminiBuddyAiService` | `BuddyRolePromptTest`, `GeminiBuddyToolsTest` | 5 |
| Page label stored with a message (F022) | `funcs/BuddyPageLabel` | `BuddyPageLabelTest` | 2 |
| A turn records changes, dedupes scopes, caps tool calls (F022) | `service/aitools/BuddyTurn` | `BuddyTurnTest` | 3 |
| Check-in kind, yesterday's names, today's first tasks, nudge (F023) | `funcs/CheckInRules` | `CheckInRulesTest` | 5 |
| Check-in text: ≤ 5 sentences, no blame words, dropped tasks named (F023) | `funcs/CheckInTextCheck` | `CheckInTextCheckTest` | 7 |
| Fixed check-in always passes the text check (F023) | `funcs/CheckInTemplate` | `CheckInTemplateTest` | 7 |
| Check-in brief: kind, facts as escaped JSON data (F023) | `funcs/CheckInBrief` | `CheckInBriefTest` | 4 |
| Replayed turns alternate: same-role neighbours joined (F023) | `funcs/ChatReplayRules` | `ChatReplayRulesTest` | 3 |
| Fallback reply lists each change, no blame words (F022) | `funcs/BuddyFallbackReply` | `BuddyFallbackReplyTest` | 2 |
| Noticed patterns: drop, no plan, completion change, always done (F021) | `funcs/NoticedPatternRules` | `NoticedPatternRulesTest` | 7 |
| Noticed item lifecycle: insert, refresh, delete, clear and return (F021) | `funcs/NoticedItemRules` | `NoticedItemRulesTest` | 6 |
| Noticed texts: no blame words, ≤ 300 chars (F021) | `funcs/NoticedItemText` | `NoticedItemTextTest` | 1 |
| Task `completed` null / true / false: finished-day outcome and what is shown (F025) | `funcs/TaskDoneRules` | `TaskDoneRulesTest` | 4 |
| Analytics figures: rates, most dropped, always done, weekday best / hardest, empty range, category minutes (F025, F026) | `funcs/AnalyticsRules` | `AnalyticsRulesTest` | 7 |
| Habit summary for Buddy: usual open time, days used, reflection days, messages, undos, low use (F025) | `funcs/HabitSummaryRules` | `HabitSummaryRulesTest` | 4 |
| Palette contrast (WCAG AA, both themes) | `application.yml` palette | `TaskPaletteContrastTest` | 1 |
| Test-suite shape (packages, names, one context; refusals checked with `error(..)`) | test classes | `TestStructureRulesTest` | 2 |

## 4. External connections → integration tests

| Connection | Test | Runs on |
|---|---|---|
| Spring Security + JWT filter: valid token accepted; missing, non-Bearer, garbage, tampered, foreign-signed or refresh token → 401 with the `ApiError` body; `/actuator/prometheus` and `/actuator/info` open, other actuator paths 401 | `JwtSecurityIntegrationTest` (8) | H2 and Postgres |
| PostgreSQL row lock on a conversation: concurrent chat messages get unique, gap-free sequence numbers | `ChatSequenceLockingIntegrationTest` (1) | Postgres only (`@RequiresPostgres`) |
| PostgreSQL row lock on the user for the 3-goal limit: concurrent goal saves never make a 4th goal (F013) | `GoalLimitLockingIntegrationTest` (1) | Postgres only (`@RequiresPostgres`) |
| PostgreSQL row lock + unique constraints for day plans: parallel loads of today (or of the weekend routine) create one row, all 200 (B017) | `DayPlanCreateLockingIntegrationTest` (2) | Postgres only (`@RequiresPostgres`) |
| Schema integrity (B018): parallel sign-ups with one email give one 201, the rest 409 or 429 with the `ApiError` body, one `users` row; a row with an unknown `user_id` and a task without a routine are refused | `SchemaIntegrityIntegrationTest` (3) | Postgres only (`@RequiresPostgres`) |

## 5. Endpoint coverage

✅ = covered through HTTP with a real token

| Endpoint | Covered by |
|---|---|
| `POST /api/v1/auth/register`, `/login`, `/refresh`, `/logout` | SignIn ✅ |
| `POST /api/v1/auth/verify-email`, `/verification-code` | EmailVerification ✅ |
| `POST /api/v1/auth/password-reset`, `/password-reset/code`, `/password-reset/password` | PasswordReset ✅ |
| `GET /api/v1/default-routine/users/{userId}` | Onboarding, DefaultRoutine, RoutineOwnership, TaskColor ✅ |
| `POST /api/v1/default-routine/{routineId}/tasks`, `PUT /tasks`, `DELETE /tasks`, `PUT /{id}` | DefaultRoutine, RoutineOwnership, TaskColor ✅ |
| `POST /api/v1/default-routine/users/{userId}` | — (not used by the frontend) |
| `GET` / `POST /api/routine-manager/daily-routine/{userId}` | DailyRoutine, RoutineOwnership, TaskColor, Reflection ✅ |
| `POST /api/routine-manager/daily-routine/{routineId}/tasks`, `PUT /tasks`, `DELETE /tasks` | DailyRoutine, RoutineOwnership, TaskColor ✅ |
| `POST /api/routine-manager/daily-routine/{userId}/{date}/task-changes` | TaskChanges ✅ |
| `POST /api/v1/default-routine/users/{userId}/task-changes` | TaskChanges ✅ |
| `/api/routine-manager/daily-reflection/{userId}/{date}` (all) | Reflection ✅ |
| `POST /api/v1/users/{userId}/buddy/check-in` | MorningCheckIn ✅ |
| `POST` / `GET /api/v1/users/{userId}/buddy/messages` | BuddyChat, BuddyActions, BuddyPartialFailure, ChatCompaction, AiRateLimit ✅ |
| `GET` / `PATCH /api/v1/users/{userId}/settings`, `GET …/profile` | UserSettings ✅ |
| `GET` / `POST /api/v1/users/{userId}/goals`, `PUT` / `DELETE …/goals/{goalId}` | PersonalGoal, GoalProposal ✅ |
| `/api/v1/users/{userId}/todos` (all, incl. `/done`, `/{id}/done`, `/{id}/schedule`) | Todo, TodoSchedule, BuddyTodo ✅ |
| `GET /api/v1/task-palette` | TaskColor ✅ |
| `POST /api/support/cron/spawn-daily-task` | TaskColor, PlanSweep ✅ |
| `POST /api/support/cron/activity-retention` | ActivityHistory ✅ |
| `POST /api/support/cron/expired-sessions` | SignIn ✅ |
| `POST /api/support/cron/noticed-check` | NoticedItems ✅ |
| `GET` / `DELETE /api/v1/users/{userId}/noticed-items`, `DELETE …/{itemId}` | NoticedItems ✅ |
| `PUT /api/v1/users/{userId}/time-zone` | TimeZone ✅ |
| `GET /api/v1/users/{userId}/activity/days` | DayOutcomes ✅ |
| `GET /api/v1/users/{userId}/analytics` | Analytics ✅ |
| `POST /api/v1/users/{userId}/events` | AppEvents ✅ |
| `GET` / `POST /api/users/{userId}/onboarding/complete` | — |

## 6. Known gaps (filed as bugs, not covered on purpose)

- The default/daily routine endpoints don't check that the routine belongs to the caller. Tests don't assert either way (`AI-project-docs/bugs/`).
- Buddy's update/delete tools read lazy task lists without a transaction. Tests call them inside one (`AI-project-docs/bugs/`).
- The `prod` profile (open-in-view off) can't serialise routine entities. Tests use the `test` profile, which the EC2 backend runs (`AI-project-docs/bugs/`).
- No AI-provider integration test yet (needs a local stand-in for the Gemini API).
