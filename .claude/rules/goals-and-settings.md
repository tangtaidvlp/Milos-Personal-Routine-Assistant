---
paths:
  - "**/routinemanager/service/*Goal*.java"
  - "**/routinemanager/service/UserSettings*.java"
  - "**/routinemanager/api/PersonalGoalController.java"
  - "**/routinemanager/api/UserSettingsController.java"
  - "**/routinemanager/funcs/Goal*.java"
  - "**/routinemanager/funcs/BuddyTone.java"
  - "**/routinemanager/model/PersonalGoal.java"
  - "**/routinemanager/model/UserSetting*.java"
  - "**/routinemanager/dto/Goal*.java"
  - "**/routinemanager/*/*Goal*Test.java"
  - "**/routinemanager/*/UserSettings*Test.java"
---

# Personal goals (F013) and user settings (F006)

Specs: `../specs/.done.F013-personal-goals/`, `../specs/.done.F006-user-profile-configuration-store/`, `../specs/.done.F014-buddy-tone/`.

## Settings
- `user_setting`: key/value rows, PK (`user_id`, `setting_key`); no row = default.
- `UserSettingsRegistry` lists the known keys with default + validation:
  - `theme`: LIGHT/DARK/SYSTEM, default SYSTEM, case-insensitive input;
  - `boardZoom`: 0.5–3.0 in 0.25 steps, JSON number only, default 1.0;
  - `showBuddyNoticed` (F021), `morningCheckIn` (F023): JSON booleans only, default true;
  - `buddyTone` (F014): an id of `funcs/BuddyTone` (`BALANCED`, `CHIEF_OF_STAFF`, `STOIC`, `SOCRATIC_PEER`, `WARM_ANCHOR`, `ACCOUNTABILITY_COACH`), case-insensitive, default `BALANCED`. Ids are persisted: never rename. Buddy reads it with `UserSettingsService.buddyTone(userId)`.
- **Add a preference** = one `SettingDefinition` in `builtIns()` + the frontend `settingsSchema.ts` entry; no DDL.
- `UserSettingsService`: reads merge defaults (unknown keys and invalid stored values are ignored); PATCH validates every key before writing (400, nothing written), upserts per key, last write wins.
- `GET /api/v1/users/{userId}/profile`: username, email, plan (always `FREE`).

## Goals
- Up to 3 per user in `personal_goal` (`user_id` FK, no JPA relation): `goal_text` ≤ 150, optional `how_to_help` ≤ 500.
- Text rules: pure `funcs/GoalRules` (trim; blank help → null; 400 with its message), shared with Buddy's proposal tool.
- `PersonalGoalService`: list oldest first (GET → `{goals, limit}`); every lookup by (user, id) → 404 `Goal not found`. `create` locks the user row (`UserRepository.findLockedById`); a 4th goal → 409 `You can have up to 3 goals.`
- Save (create/update): Buddy checks every new or changed goal (US5):
  1. rules → 400;
  2. limit pre-check → 409 / owned goal → 404 (an unchanged update skips the review);
  3. `GoalReviewer` (realistic, achievable, safe) **outside** a transaction;
  4. the locked write (`TransactionTemplate`) → `GoalSaveView{goal, review}`, 201 (create) / 200 (update).
- Refused → 200 `GoalSaveView{goal: null, review{reason, suggestion}}`, nothing saved (not an `ApiError`, which can't carry the suggestion). Reviewer failure → 503 `REVIEW_UNAVAILABLE`.
- `GeminiGoalReviewer`: tool-less client + structured output, cleaned by `funcs/GoalReviewRules`. `MockGoalReviewer` refuses text containing "impossible" (tests, e2e).
