---
paths:
  - "**/routinemanager/service/reflection/**/*.java"
  - "**/routinemanager/service/aitools/ReflectionAiTools.java"
  - "**/routinemanager/api/DailyReflectionController.java"
  - "**/routinemanager/api/AppConfigController.java"
  - "**/routinemanager/config/ReflectionProperties.java"
  - "**/routinemanager/model/*Reflection*.java"
  - "**/routinemanager/dto/Reflection*.java"
  - "**/routinemanager/*/Reflection*Test.java"
  - "**/routinemanager/*/AppConfig*Test.java"
---

# Reflection (F007) and its switch (F024)

Specs: `../specs/.done.F007-reflection/`, `../specs/.done.F024-toggle-off-reflection/`.

## Model
- A reflection = what really happened on a day, next to the plan (`DailyRoutine`).
- `daily_reflection`: unique (user, date), `color_cursor`, `feedback_text`/`feedback_at`, `content_updated_at`.
- `reflection_task.planned_task_id`: plain UUID link to the `daily_task` it was copied from (no FK); null = unplanned.

## Rules (`service/reflection/ReflectionService`)
- Created on demand; copies the plan **once**, never re-syncs.
- **Never writes the plan**: not even `ensureDailyRoutine` for a past day without one.
- Today and past dates only; future → 400.
- Reflection tasks are never shifted for overlaps.
- Every task id is looked up inside the (user, date) reflection; 404 otherwise.
- `/api/routine-manager/daily-reflection/{userId}/{date}`: GET (read only), POST (create-or-get), `/tasks` POST/PUT/DELETE, `/feedback` POST. All return `ReflectionView`.
- `ReflectionComparisonService` groups the tasks (returned in every `ReflectionView`): AS_PLANNED; CHANGED (same link, other time or duration); SKIPPED; UNPLANNED (no link, a dangling link, or a 2nd link to one plan task).

## Buddy's note
- `ReflectionFeedbackService` → `BuddyAiService.feedback(BuddyPrompt, view)`: no tools; tone: positive first, ≤ 2 gentle suggestions, no harsh words. AI failure → 503, old note kept.
- `stale` = `feedback_at < content_updated_at`.
- The reflection itself is edited from the one Buddy chat with `ReflectionAiTools`.

## Switch (F024)
- `app.reflection.enabled` (`ReflectionProperties`, env `APP_REFLECTION_ENABLED`): default **off**; the test profile turns it on; a test turns it off with `doReturn(false).when(reflectionProps).enabled()`.
- While off:
  - every `/daily-reflection/**` endpoint → 404 `Reflection is not available`, before the user check; nothing changes; saved reflections stay;
  - Buddy gets no `ReflectionAiTools` (incl. `getReflection`) and no reflection notes in its context;
  - the `CHAT` role text says reflections are off (`BuddyRolePrompt.forCall(call, enabled)`);
  - a `REFLECTION` page is read as `TODAY` (`BuddyPageRules.parse(..., enabled)`).
- `GET /api/v1/app-config` → `{reflectionEnabled, aheadPlanDays}` tells the UI (any signed-in user).
