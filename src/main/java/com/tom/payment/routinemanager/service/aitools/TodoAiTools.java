package com.tom.payment.routinemanager.service.aitools;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tom.payment.routinemanager.dto.TodoRef;
import com.tom.payment.routinemanager.dto.TodoRequest;
import com.tom.payment.routinemanager.dto.TodoView;
import com.tom.payment.routinemanager.funcs.JsonFunc;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.service.TaskCategoryService;
import com.tom.payment.routinemanager.service.TodoScheduleService;
import com.tom.payment.routinemanager.service.TodoService;
import com.tom.payment.routinemanager.service.UserService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Buddy's to-do tools (F030, contracts/todos-api.md). Rules, limits and ownership are the services'.
 * There is deliberately no tool that deletes: a deletion is only proposed.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TodoAiTools {

    private static final Set<String> CLEARABLE =
            Set.of("notes", "dueDate", "priority", "durationMinutes", "category", "steps");

    private final TodoService todoService;
    private final TodoScheduleService todoScheduleService;
    private final TaskCategoryService taskCategoryService;
    private final UserService userService;
    private final JsonFunc jsonFunc;

    public record StepInput(String text, @ToolParam(required = false) Boolean done) {
    }

    public record TodoInput(
            @ToolParam(required = false, description = "Title, required for a new to-do") String title,
            @ToolParam(required = false) String notes,
            @ToolParam(required = false, description = "yyyy-MM-dd") String dueDate,
            @ToolParam(required = false, description = "HIGH, MEDIUM or LOW") String priority,
            @ToolParam(required = false) Integer durationMinutes,
            @ToolParam(required = false, description = "Exact name of one of the user's categories") String category,
            @ToolParam(required = false, description = "Checklist steps; on update they replace the whole list") List<StepInput> steps) {
    }

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    record Listed(UUID id, String title, String notes, String dueDate, String priority, Integer durationMinutes,
            String category, List<TodoView.Step> steps, boolean done, Slot scheduled) {
    }

    record Slot(String date, String start) {
    }

    @Tool(description = "List the user's to-dos with their ids: the open ones, or with done=true the last 50 done. "
            + "The to-do list is separate from the day plan.")
    public String listTodos(ToolContext toolContext, @ToolParam(description = "true for done to-dos") boolean done) {
        return run(toolContext, userId -> {
            List<TodoView> todos = done ? todoService.done(userId, 0).todos() : todoService.list(userId).todos();
            Map<UUID, String> categories = taskCategoryService.namesById(userId);
            return jsonFunc.parseToJson(Map.of("todos", todos.stream().map(t -> listed(t, categories)).toList()));
        });
    }

    @Tool(description = "Add one or more to-dos. Only the title is required; leave everything else empty unless the user gives it. "
            + "All are added or none.")
    public String addTodos(ToolContext toolContext, @ToolParam(description = "The new to-dos") List<TodoInput> todos) {
        return run(toolContext, userId -> {
            List<TodoRequest> requests = todos.stream().map(input -> new TodoRequest(input.title(), input.notes(),
                    date(input.dueDate()), text(input.priority()), input.durationMinutes(),
                    categoryId(userId, input.category()), steps(input.steps()))).toList();
            List<TodoView> added = todoService.createAll(userId, requests);
            record(toolContext, "Added to-do " + titles(added));
            return "Added " + added.size() + " to-do(s).";
        });
    }

    @Tool(description = "Change one to-do. Empty fields keep their value; to empty an optional field name it in clearFields.")
    public String updateTodo(ToolContext toolContext,
            @ToolParam(description = "The to-do id from listTodos") String id,
            @ToolParam(description = "Only the fields to change") TodoInput fields,
            @ToolParam(required = false, description = "Fields to empty: notes, dueDate, priority, durationMinutes, category, steps") List<String> clearFields) {
        return run(toolContext, userId -> {
            Set<String> cleared = clearFields == null ? Set.of() : Set.copyOf(clearFields);
            if (!CLEARABLE.containsAll(cleared)) {
                return "Not done: clearFields can only name " + String.join(", ", CLEARABLE.stream().sorted().toList()) + ".";
            }
            LocalDate dueDate = date(fields.dueDate());
            UUID categoryId = categoryId(userId, fields.category());
            TodoView updated = todoService.update(userId, todoId(id), now -> new TodoRequest(
                    fields.title() != null ? fields.title() : now.title(),
                    merged(cleared.contains("notes"), text(fields.notes()), now.notes()),
                    merged(cleared.contains("dueDate"), dueDate, now.dueDate()),
                    merged(cleared.contains("priority"), text(fields.priority()), now.priority()),
                    merged(cleared.contains("durationMinutes"), fields.durationMinutes(), now.durationMinutes()),
                    merged(cleared.contains("category"), categoryId, now.categoryId()),
                    merged(cleared.contains("steps"), steps(fields.steps()), now.steps())));
            record(toolContext, "Changed to-do " + titles(List.of(updated)));
            return "Updated the to-do.";
        });
    }

    @Tool(description = "Mark to-dos done (done=true) or reopen them (done=false). All or none.")
    public String setTodosDone(ToolContext toolContext,
            @ToolParam(description = "To-do ids from listTodos") List<String> ids,
            @ToolParam(description = "true = done, false = reopen") boolean done) {
        return run(toolContext, userId -> {
            List<TodoView> changed = todoService.setDoneAll(userId, ids.stream().map(TodoAiTools::todoId).toList(),
                    done, ActivityActor.BUDDY);
            String summary = (done ? "Marked as done: " : "Reopened: ") + titles(changed);
            record(toolContext, summary);
            changed.forEach(todo -> recordDay(toolContext, todo.scheduled(), summary));
            return (done ? "Marked done: " : "Reopened: ") + changed.size() + " to-do(s).";
        });
    }

    @Tool(description = "Put a to-do on the plan of today or a planned future day; scheduling again moves it.")
    public String scheduleTodo(ToolContext toolContext,
            @ToolParam(description = "The to-do id from listTodos") String id,
            @ToolParam(description = "The date in yyyy-MM-dd format") String date,
            @ToolParam(description = "Start time HH:mm") String startTime) {
        return run(toolContext, userId -> {
            UUID todoId = todoId(id);
            TodoView.Scheduled before = todoService.get(userId, todoId).scheduled();
            TodoView todo = todoScheduleService.schedule(userService.getUserById(userId), todoId, date(date),
                    startTime == null ? null : LocalTime.parse(startTime), ActivityActor.BUDDY);
            String summary = "Scheduled " + titles(List.of(todo)) + " for " + todo.scheduled().date() + " at "
                    + todo.scheduled().startTime();
            record(toolContext, summary);
            recordDay(toolContext, before, summary);
            recordDay(toolContext, todo.scheduled(), summary);
            return summary + ".";
        });
    }

    @Tool(description = "Take a to-do off the plan. The to-do itself stays on the list.")
    public String unscheduleTodo(ToolContext toolContext, @ToolParam(description = "The to-do id from listTodos") String id) {
        return run(toolContext, userId -> {
            UUID todoId = todoId(id);
            TodoView.Scheduled before = todoService.get(userId, todoId).scheduled();
            if (before == null) {
                return "Nothing to do: the to-do is not scheduled.";
            }
            TodoView todo = todoScheduleService.unschedule(userService.getUserById(userId), todoId, ActivityActor.BUDDY);
            String summary = "Took " + titles(List.of(todo)) + " off the plan for " + before.date();
            record(toolContext, summary);
            recordDay(toolContext, before, summary);
            return summary + ".";
        });
    }

    @Tool(description = "Propose deleting to-dos. Nothing is deleted: the user has to confirm in the app.")
    public String proposeTodoDeletion(ToolContext toolContext, @ToolParam(description = "To-do ids from listTodos") List<String> ids) {
        return run(toolContext, userId -> {
            List<TodoRef> found = ids.stream().map(id -> todoService.get(userId, todoId(id)))
                    .map(todo -> new TodoRef(todo.id(), todo.title())).toList();
            BuddyToolContext.turn(toolContext).ifPresent(turn -> turn.proposeTodoDeletion(found));
            return "Not deleted yet: the user has to confirm the deletion of " + found.size() + " to-do(s) in the app.";
        });
    }

    /** Signed-in user and tool-call cap first (the cap's exception must get out), then errors as readable replies. */
    private String run(ToolContext toolContext, Function<UUID, String> work) {
        UUID userId = BuddyToolContext.userIdOrNull(toolContext);
        if (userId == null) {
            return BuddyToolContext.NO_USER;
        }
        BuddyToolContext.countToolCall(toolContext);
        try {
            return work.apply(userId);
        } catch (ResponseStatusException e) {
            return "Not done: " + e.getReason();
        } catch (DateTimeParseException e) {
            return "Not done: dates must be yyyy-MM-dd and times HH:mm.";
        } catch (RuntimeException e) {
            log.warn("Buddy to-do tool failed: {}", e.getClass().getSimpleName());
            return "Not done: something went wrong.";
        }
    }

    private UUID categoryId(UUID userId, String name) {
        if (text(name) == null) {
            return null;
        }
        return taskCategoryService.findByName(userId, name)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown category '" + name + "'."))
                .getId();
    }

    private static UUID todoId(String id) {
        try {
            return UUID.fromString(Objects.requireNonNullElse(id, ""));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, TodoService.NOT_FOUND);
        }
    }

    /** The model often sends "" for a field it means to leave out. */
    private static String text(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static LocalDate date(String value) {
        return text(value) == null ? null : LocalDate.parse(value);
    }

    private static List<TodoRequest.Step> steps(List<StepInput> steps) {
        return steps == null ? null : steps.stream().map(s -> new TodoRequest.Step(s.text(), s.done())).toList();
    }

    private static <T> T merged(boolean isCleared, T given, T current) {
        if (isCleared) {
            return null;
        }
        return given != null ? given : current;
    }

    private static Listed listed(TodoView todo, Map<UUID, String> categories) {
        TodoView.Scheduled block = todo.scheduled();
        return new Listed(todo.id(), todo.title(), todo.notes(), Objects.toString(todo.dueDate(), null),
                Objects.toString(todo.priority(), null), todo.durationMinutes(), categories.get(todo.categoryId()),
                todo.steps(), todo.done(),
                block == null ? null : new Slot(block.date().toString(), block.startTime().toString()));
    }

    private static String titles(List<TodoView> todos) {
        return BuddyChange.quoted(todos.stream().map(TodoView::title).toList());
    }

    private static void record(ToolContext toolContext, String summary) {
        BuddyToolContext.record(toolContext, BuddyChange.todo(summary));
    }

    private static void recordDay(ToolContext toolContext, TodoView.Scheduled block, String summary) {
        if (block != null) {
            BuddyToolContext.record(toolContext, BuddyChange.day(block.date(), summary));
        }
    }
}
