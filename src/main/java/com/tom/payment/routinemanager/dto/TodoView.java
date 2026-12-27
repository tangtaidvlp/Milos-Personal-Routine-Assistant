package com.tom.payment.routinemanager.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.tom.payment.routinemanager.model.DailyTask;
import com.tom.payment.routinemanager.model.Todo;
import com.tom.payment.routinemanager.model.TodoPriority;
import com.tom.payment.routinemanager.model.TodoStep;

/** One to-do as the API returns it (specs/F030 contracts/todos-api.md). Build it inside the transaction. */
public record TodoView(UUID id, String title, String notes, LocalDate dueDate, TodoPriority priority,
        Integer durationMinutes, UUID categoryId, List<Step> steps, boolean done, OffsetDateTime completedAt,
        OffsetDateTime createdAt, Scheduled scheduled) {

    public record Step(String text, boolean done) {

        static Step of(TodoStep step) {
            return new Step(step.text(), step.done());
        }
    }

    /** The linked timeline block, also when its day has passed. */
    public record Scheduled(UUID taskId, LocalDate date, @JsonFormat(pattern = "HH:mm") LocalTime startTime,
            int durationMinutes) {

        static Scheduled of(DailyTask block) {
            return block == null ? null : new Scheduled(block.getId(), block.getDailyRoutine().getDate(),
                    block.getStartTime(), block.getDurationMinutes());
        }
    }

    /** {@code block} is null when the to-do isn't scheduled. */
    public static TodoView of(Todo todo, DailyTask block) {
        return new TodoView(todo.getId(), todo.getTitle(), todo.getNotes(), todo.getDueDate(), todo.getPriority(),
                todo.getDurationMinutes(), todo.getCategoryId(), todo.getSteps().stream().map(Step::of).toList(),
                todo.isDone(), todo.getCompletedAt(), todo.getCreatedAt(), Scheduled.of(block));
    }
}
