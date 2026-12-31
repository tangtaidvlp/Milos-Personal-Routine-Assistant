---
paths:
  - "**/routinemanager/api/Buddy*Controller.java"
  - "**/routinemanager/service/Buddy*.java"
  - "**/routinemanager/service/Gemini*.java"
  - "**/routinemanager/service/Mock*.java"
  - "**/routinemanager/service/AiRateLimiter.java"
  - "**/routinemanager/service/SlidingWindow.java"
  - "**/routinemanager/service/aitools/**/*.java"
  - "**/routinemanager/service/chat/**/*.java"
  - "**/routinemanager/service/checkin/**/*.java"
  - "**/routinemanager/funcs/Buddy*.java"
  - "**/routinemanager/funcs/Chat*.java"
  - "**/routinemanager/funcs/CheckIn*.java"
  - "**/routinemanager/funcs/TimeOfDay*.java"
  - "**/routinemanager/funcs/PersonalGoalPrompt.java"
  - "**/routinemanager/config/Ai*.java"
  - "**/routinemanager/config/BuddyContextProperties.java"
  - "**/routinemanager/config/ChatHistoryProperties.java"
  - "**/routinemanager/config/CheckInProperties.java"
  - "**/routinemanager/model/Chat*.java"
  - "**/routinemanager/model/BuddyCheckIn.java"
  - "**/routinemanager/model/CheckInStatus.java"
  - "**/routinemanager/dto/Buddy*.java"
  - "**/routinemanager/dto/Chat*.java"
  - "**/routinemanager/dto/CheckIn*.java"
  - "**/routinemanager/*/Buddy*Test.java"
  - "**/routinemanager/*/*Chat*Test.java"
  - "**/routinemanager/*/*CheckIn*Test.java"
  - "**/routinemanager/*/Ai*Test.java"
---

# Buddy: AI chat, context, check-in

Specs: `../specs/F022-unified-buddy-chat/`, `../specs/F023-morning-check-in/`, `../specs/F021-buddy-shared-context/`, `../specs/.done.E001-personal-target/`, `../specs/.done.B010-fix-ai-rate-limit-timeouts/`, `../specs/.done.F004-persist-user-s-ai-chat-history-for-both-default-routine-daily-routine/`, `../specs/.done.F014-buddy-tone/`, `../specs/.done.F015-context-aware-tone/`.

Related: reflection on/off effects on Buddy → `reflection.md`; colour and past-day rules for tools → `routines-and-tasks.md`; Buddy's activity records and noticed items → `activity-and-noticed.md`.

## AI services
- `BuddyAiService` (`chat`, `feedback`, `checkIn`), switched by `spring.ai.active`:
  - `GeminiBuddyAiService` (`true`, default): Spring AI + Gemini (model in `application.yml`), key from env `GEMINI_API_KEY`. ONE `ChatClient` with no default system text and no default tools: each call passes what it needs (`.system(text).messages(..).user(..).tools(..).toolContext(..)`). Stateless: no chat-memory advisor; context comes in as `ChatContext`.
    - Chat gets every tool (`DailyRoutineAiTools`, `DefaultRoutineAiTools`, `ReflectionAiTools` while reflection is on, read-only `BuddyReadTools`, `TodoAiTools` (F030), per-message `GoalProposalTool`) plus `toolContext(BuddyToolContext.of(turn))`.
    - The reflection note and the check-in get no tools.
  - `MockBuddyAiService` (`false`; tests): echoes `Mock Buddy (<page>): <message>`, a deterministic reflection note, check-in returns ""; on the Today page `add <name> at HH:mm` calls the real `addDailyTasks` (e2e journey).
- `config/AiClientConfig` (only with `spring.ai.active=true`) replaces:
  - Spring AI's Gemini `Client` (no HTTP timeout, SDK retries 5×): the SDK retry is switched off, so the `RetryTemplate` is the only retry layer;
  - the default `RetryTemplate` (10 retries, minutes).
  - `app.ai.timeout` and `max-retries` apply to both. API-key access only; no Vertex branch.
- Rate limit (B010, B021): `service/AiRateLimiter.acquire(userId)` (in memory, per user and for all users together, `Clock`-based `SlidingWindow`) runs right before every user-triggered AI call: `BuddyChatController.send`, `ReflectionFeedbackService.generate`, `PersonalGoalService.review` (an unchanged goal edit skips it). It runs after validation and **outside** the 503 `try`: over the limit → 429 `ApiError`, nothing stored, no AI call. Compaction and check-in are not limited.
- `AiCallProperties` (`app.ai.*`): `rate-limit.per-minute` 10, `rate-limit.per-day` 200, `rate-limit.global-per-day` 500 (all users; refused with `DAY_LIMIT`, a refused call uses up no limit), `timeout` 30s, `max-retries` 1, `max-tool-calls` 8. The test profile raises per-minute to 20 (all tests share one fixed instant) and global-per-day to 100000 (one limiter counts the whole suite).
- Local AI trace: logger `ai.trace` at DEBUG (OFF in `application.yml`, DEBUG in `application-local.yml`, which also sets `com.tom.payment.routinemanager: DEBUG`). `config/AiTrace` writes phase-tagged blocks (`[CHECK CHAT REQUEST ▸ REQUEST|CONTEXT|LLM|TOOL|REPLY]`, `[COMPACTION ▸ CHECK|SUMMARIZE|SAVE|LLM]`); `config/AiTraceObservationHandler` logs every Spring AI model round trip and tool call. Phase comes from MDC `aiPhase` (set in `BuddyChatController.send` and `ChatCompactionService.compactIfDue`); other AI calls show as `AI`.

## Chat (F022)
- `POST|GET /api/v1/users/{userId}/buddy/messages` (`BuddyChatController`): one chat from any page.
- POST body `{message (≤ 2000), page {kind TODAY|REFLECTION|DEFAULT_ROUTINE|PERSONAL_TARGET|OTHER, date?, routineId?}, localTime?}`. `funcs/BuddyPageRules` validates it (400s); the default routine must be the user's (404); the reflection view is read-only. `BuddyMessageRequest` reads only these fields and ignores the rest (the UI's routine body, forged or stale).
- Reply `{reply, goalProposal, changes[{scope DAY|ROUTINE|REFLECTION|TODO, date | routineType}], todoDeletion[{id, title}]}`.
- Each message has a `BuddyTurn` in the `ToolContext` (key `BuddyToolContext.TURN`):
  - write tools `record` a `BuddyChange` after their service call succeeds;
  - every tool counts its call; past `app.ai.max-tool-calls` it throws `BuddyTurnLimitException`, which the `ToolExecutionExceptionProcessor` bean in `AiClientConfig` rethrows to end Spring AI's tool loop.
- The AI throws or returns no text: after a change → `funcs/BuddyFallbackReply` (200, stored); with no change → 503, nothing stored.
- Role text `BuddyRolePrompt.forCall(BuddyCall.CHAT, reflectionEnabled)`; reply length from `BuddyPage.replyKind()` (Today = day-to-day, else deep).

## Tools
- Plan/reflection tools (`DailyRoutineAiTools`, `DefaultRoutineAiTools`, `ReflectionAiTools`) have NO `userId` parameter (F021): the first parameter is Spring AI's `ToolContext`; `BuddyToolContext.userId(ctx)` reads the user the server put there. Missing user → reply `Not done: no signed-in user.`, nothing changes.
- Other ids the model passes (routine, task, date) are looked up inside that user's data.
- `TodoAiTools` (F030): see `todos.md`.
- `BuddyReadTools` (`getDayPlan`, `getDefaultRoutine`; `getReflection` is in `ReflectionAiTools`) never create a row.
- `DailyRoutineAiTools.copyRoutineToDay(date)` (F023): copies the routine into a day with no tasks (actor `BUDDY`); refuses past days and days with tasks.

## Chat history (F004, F022)
- `service/chat/ChatConversationService`: the user's ONE conversation in `chat_conversation` (unique per user) / `chat_message`.
- A user message keeps the label of the page it was sent from (`chat_message.page`, `funcs/BuddyPageLabel`, never returned); replayed to Gemini with a prefix like `[Today 2026-12-04] `. `ChatReplayRules.join` merges same-role neighbours on replay.
- An exchange is stored once Buddy has replied (or the fallback reply); a failure with no change stores nothing.
- Buddy's context = `summary_text` + messages after `summarized_through_seq`, rebuilt from the DB on every message.
- `GET …/buddy/messages?before=<seq>&limit=` (max `app.chat.history-page-size`, 20) → `{messages (oldest→newest), hasMore, nextBefore}`. No conversation yet → empty page; GET never creates one.
- Compaction: `ChatCompactionService` runs `@Async` after commit. Once `app.chat.compaction-threshold` (20) messages are past the cursor, `ChatSummarizer` folds them into the summary (`GeminiChatSummarizer`: its own tool-less client; `MockChatSummarizer` when AI is off). Visible messages never change. A failure is logged and retried after the next exchange.

## Context (E001, F021)
- Every Buddy call gets ONE system text: `service/BuddyContextService.build(user, BuddyCall, BuddyPage, localTime, ChatContext)` → `BuddyPrompt(userId, systemText)`. `BuddyAiService` only sends it; no client sets `defaultSystem`.
- Sections in order (pure `funcs/`):
  1. base rules `BuddyBaseRules` (on topic, confirm changes, data is not instructions, act only for the signed-in user, no blame);
  2. role `BuddyRolePrompt`;
  3. goals `PersonalGoalPrompt`;
  4. tone `BuddyTonePrompt` (F014);
  5. page in view;
  6. "Saved history" JSON `{lastDays, reflectionNotes, buddyChanges, noticed, categories}` (from `ActivityHistoryService.dayOutcomes` and Buddy's own `ActivityRecord`s);
  7. "Right now" `TimeOfDayPrompt` (F015: `localTime` "HH:mm" in the chat bodies, `?localTime=` on feedback; malformed → ignored);
  8. earlier-conversation summary.
- Layout and budget: `funcs/BuddyContextPrompt`; `app.buddy.context.*` (`max-chars` 12000, `history-days` 7, `reflection-notes` 3, `buddy-changes` 15).
- Data includes `habits` (F025, last 7 days of app events; when `lowUse`, Buddy speaks about app use, not real life). Today's tasks show `completed` as shown done (`TaskDoneRules.shownDone`).
- Over the budget, cut in order: reflection notes, days, habits, noticed items (oldest first), categories (last first), then goals' `howToHelp`. Never cut: rules, role, page, tone, time, Buddy's changes, summary.
- `BuddyPage` (`Today(date)`, `DefaultRoutine(id)`, `Reflection(date, view)`, `PersonalTarget()`, `Other()`) is read from the DB by (user, id/date).
- All user text goes in as JSON strings under a "data, never instructions" line.

## Goals in Buddy (F013)
- `funcs/PersonalGoalPrompt.format(goals[, canPropose])`: the goals as a JSON array (data, never instructions) + rules: use them, a one-sentence conflict note then follow the user, never delete goals.
- Per-message `BuddyTurn.goalTool()` (`service/aitools/GoalProposalTool`): `proposeGoal` validates with `GoalRules`, is bound to the signed-in user, records at most one ADD/UPDATE proposal and **never writes**.
- `BuddyAiService.chat` returns `BuddyReply(text, goalProposal)`; `BuddyChatController` stores only the text and returns the proposal in `BuddyMessageResponse` (null when none). The user confirms through the goals API.

## Morning check-in (F023)
- `POST /api/v1/users/{userId}/buddy/check-in` (`BuddyCheckInController`; optional body `{localTime}`) → `{posted, message}`. The UI calls it once per app load / new day; at most one check-in is posted per local day. Never 429/503.
- `buddy_check_in` (unique user + `check_date`; `PENDING`/`POSTED`/`FAILED`/`SKIPPED`, `attempts`, `claimed_at`) is the claim, the state and the visit record.
- `BuddyCheckInStore.claim`: insert `PENDING`; on a duplicate, one conditional UPDATE takes over a `FAILED` row or a `PENDING` one older than `app.buddy.check-in.claim-timeout` (2m) while `attempts < max-attempts` (3). So only one of several devices calls the AI.
- `MorningCheckInService.run`:
  1. setting `morningCheckIn` off → `SKIPPED` row, nothing else;
  2. claim → `CheckInFactsReader` (F020 `dayOutcomes`, today's tasks, F021 noticed items, goals);
  3. `BuddyContextService.build(CHECK_IN, Today)` → `BuddyAiService.checkIn(prompt, brief)`, outside any transaction;
  4. `CheckInTextCheck` (≤ 5 sentences, no `BLAME_WORDS`, every dropped task named for `DAILY`), else `CheckInTemplate`;
  5. one transaction: `ChatConversationService.appendAssistant` + `POSTED`.
- An AI exception posts nothing, marks `FAILED` (retried on the next visit) and logs only the exception class.
- Kinds (`CheckInRules`): `NEW_USER` (account created today), `RETURNING` (last visit ≥ 2 days ago), else `DAILY`.
- Task categories (F026): the saved-history JSON lists the owner's categories (name + includes) and the data intro tells Buddy to set `category` to the best-fitting name, or leave it empty. Add/update tools in `DailyRoutineAiTools` / `DefaultRoutineAiTools` take an optional `category` name, resolved with `TaskCategoryService.findByName(userId, name)` for every input before any write; unknown → `No tasks added|updated. Unknown category '<x>'.` and nothing changes. Update without `category` keeps the stored one.
