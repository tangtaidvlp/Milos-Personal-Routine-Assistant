package com.tom.payment.routinemanager.funcs;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.tom.payment.routinemanager.dto.TodoRequest;
import com.tom.payment.routinemanager.model.TodoPriority;
import com.tom.payment.routinemanager.model.TodoStep;

/**
 * Input and limit rules of to-dos (specs/F030-todo-list). Pure: no Spring, no database.
 * The messages are mirrored in the frontend's {@code todoRules.ts}.
 */
public final class TodoRules {

    public static final int TITLE_MAX = 255;
    public static final int NOTES_MAX = 1000;
    public static final int STEPS_MAX = 50;
    public static final int STEP_TEXT_MAX = 255;
    private static final int MINUTES_PER_DAY = 1440;

    public static final String TITLE_REQUIRED = "Title is required.";
    public static final String TITLE_TOO_LONG = "Title must be " + TITLE_MAX + " characters or fewer.";
    public static final String NOTES_TOO_LONG = "Notes must be " + NOTES_MAX + " characters or fewer.";
    public static final String BAD_DURATION = "Duration must be between 1 minute and 24 hours.";
    public static final String BAD_PRIORITY = "Priority must be HIGH, MEDIUM or LOW.";
    public static final String TOO_MANY_STEPS = "A to-do can have up to " + STEPS_MAX + " steps.";
    public static final String STEP_REQUIRED = "Step text is required.";
    public static final String STEP_TOO_LONG = "Step text must be " + STEP_TEXT_MAX + " characters or fewer.";
    public static final String PAST_DAY = "Past days can't be scheduled.";
    public static final String PLAN_DAY_FIRST = "Plan this day first.";
    public static final String REOPEN_FIRST = "Reopen the to-do before scheduling it.";

    /** A request after trimming and checking. */
    public record Content(String title, String notes, LocalDate dueDate, TodoPriority priority, Integer durationMinutes,
            UUID categoryId, List<TodoStep> steps) {
    }

    private TodoRules() {
    }

    /** Throws {@link IllegalArgumentException} (its message is the 400 body) for input a to-do can't hold. */
    public static Content normalize(TodoRequest request) {
        return new Content(title(request.title()), notes(request.notes()), request.dueDate(),
                priority(request.priority()), duration(request.durationMinutes()), request.categoryId(),
                steps(request.steps()));
    }

    public static String limitReached(int cap) {
        return "You can have up to " + cap + " open to-dos.";
    }

    private static String title(String title) {
        return requiredText(title, TITLE_MAX, TITLE_REQUIRED, TITLE_TOO_LONG);
    }

    private static String notes(String notes) {
        if (notes == null || notes.isBlank()) {
            return null;
        }
        return requiredText(notes, NOTES_MAX, null, NOTES_TOO_LONG);
    }

    private static TodoPriority priority(String priority) {
        if (priority == null) {
            return null;
        }
        try {
            return TodoPriority.valueOf(priority);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(BAD_PRIORITY);
        }
    }

    private static Integer duration(Integer minutes) {
        if (minutes != null && (minutes < 1 || minutes > MINUTES_PER_DAY)) {
            throw new IllegalArgumentException(BAD_DURATION);
        }
        return minutes;
    }

    private static List<TodoStep> steps(List<TodoRequest.Step> steps) {
        if (steps == null) {
            return List.of();
        }
        if (steps.size() > STEPS_MAX) {
            throw new IllegalArgumentException(TOO_MANY_STEPS);
        }
        return steps.stream().map(TodoRules::step).toList();
    }

    private static TodoStep step(TodoRequest.Step step) {
        String text = requiredText(step == null ? null : step.text(), STEP_TEXT_MAX, STEP_REQUIRED, STEP_TOO_LONG);
        return new TodoStep(text, Boolean.TRUE.equals(step.done()));
    }

    private static String requiredText(String text, int max, String blankMessage, String tooLongMessage) {
        String trimmed = text == null ? "" : text.strip();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(blankMessage);
        }
        if (trimmed.length() > max) {
            throw new IllegalArgumentException(tooLongMessage);
        }
        return trimmed;
    }
}
