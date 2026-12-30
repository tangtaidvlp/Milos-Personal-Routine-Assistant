---
paths:
  - "**/routinemanager/*/*Lesson*.java"
  - "**/routinemanager/config/LessonProperties.java"
---

# Self lessons (F029)

Spec: `../specs/F029-self-lessons/`.
- `/api/v1/users/{userId}/lessons`: GET `{lessons, limit}` newest first; POST 201; PUT `/{lessonId}`; DELETE 204. Lookup by (user, id) → 404 `Lesson not found`.
- Text only: `funcs/LessonRules` (trim, 1-1000 chars, 400 with its message).
- Cap = `app.lessons.max-per-user` (default 100, env `APP_LESSONS_MAX_PER_USER`); `create` counts under the user-row lock, over the cap → 409.
- Lessons are never sent to Buddy or any AI prompt.
