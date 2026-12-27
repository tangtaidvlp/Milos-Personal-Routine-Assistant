---
paths:
  - "**/routinemanager/*/*Todo*.java"
  - "**/routinemanager/config/TodoProperties.java"
  - "**/routinemanager/service/DailyRoutineService.java"
---

# To-do list (F030)

Spec: `../specs/F030-todo-list/` (API: `contracts/todos-api.md`).
- `/api/v1/users/{userId}/todos`; lookup by (user, id) → 404 `To-do not found`. Input rules: `funcs/TodoRules` (messages mirrored in the frontend).
- Cap = `app.todos.max-open` (500, env `APP_TODOS_MAX_OPEN`) open to-dos, counted under the user-row lock on create and on reopen (either side) → 409.
- Link = `daily_task.todo_id` (unique, read-only in the API). Removing a block by any path unschedules the to-do.
- `TodoLinkService` owns done-state sync: a linked block's `completed` is never null (so it isn't auto-done), and `completed_at` and `completed` change in one transaction. Any new code that writes `completed` on an existing day task must call `followBlock`.
- Schedule (`TodoScheduleService`): done → 409; past day → 400; future day without a plan → 409 (today's plan is created); a current or future block is replaced, a past one only unlinked. The block goes through `addDailyTasks` (colour, 3-task cap, activity).
- `task-changes` `create[].todoId` relinks (undo) only the user's own unlinked to-do, else an ordinary task; the block takes the to-do's done state.
- Deleting a to-do unlinks its block; deleting a category clears it on to-dos (in the service).
- A list loads in 3 queries (to-dos, batched steps, linked blocks): keep it free of N+1.
- Buddy (`service/aitools/TodoAiTools`, 7 tools): goes through `TodoService` / `TodoScheduleService` as actor `BUDDY`; batches are all or nothing (`createAll`, `setDoneAll`); a partial update merges inside `TodoService.update`. No tool deletes: `proposeTodoDeletion` puts `{id, title}` on the turn → `todoDeletion` in the reply. A change records scope `TODO`, plus `DAY` for every date whose block it touched.
