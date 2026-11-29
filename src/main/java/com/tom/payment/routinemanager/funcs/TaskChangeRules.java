package com.tom.payment.routinemanager.funcs;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.dto.RoutineTaskInput;
import com.tom.payment.routinemanager.dto.TaskChangesRequest;

/**
 * Input rules of "apply task changes" (F018, contracts/task-changes-api.md). Pure, so it needs no Bean Validation:
 * every 400 problem is reported before the 404 for ids that are not tasks of the routine.
 */
public final class TaskChangeRules {

    public static final int MAX_CHANGES = 500;
    public static final int MAX_TEXT_LENGTH = 255;

    public static final String TOO_MANY = "Too many changes in one request.";
    public static final String NAME_REQUIRED = "Task name is required.";
    public static final String NAME_TOO_LONG = "Task name is too long.";
    public static final String DESCRIPTION_TOO_LONG = "Task description is too long.";
    public static final String START_REQUIRED = "startTime is required.";
    public static final String UPDATE_ID_REQUIRED = "Every updated task needs an id.";
    public static final String DELETE_ID_REQUIRED = "Every deleted task needs an id.";
    public static final String CHANGED_TWICE = "A task can only be changed once per request.";
    public static final String TASK_NOT_FOUND = "Task not found";

    private TaskChangeRules() {
    }

    /**
     * @param routineTaskIds ids of the tasks of the routine the request is applied to
     * @throws ResponseStatusException 400 for malformed input, 404 for an update/delete id outside the routine
     */
    public static void requireValid(TaskChangesRequest request, Set<UUID> routineTaskIds) {
        int total = request.create().size() + request.update().size() + request.delete().size();
        if (total > MAX_CHANGES) {
            throw badRequest(TOO_MANY);
        }
        request.create().forEach(TaskChangeRules::requireValidContent);
        request.update().forEach(task -> {
            if (task.id() == null) {
                throw badRequest(UPDATE_ID_REQUIRED);
            }
            requireValidContent(task);
        });
        if (request.delete().stream().anyMatch(id -> id == null)) {
            throw badRequest(DELETE_ID_REQUIRED);
        }
        requireEachIdOnce(request);
        Stream.concat(request.update().stream().map(RoutineTaskInput::id), request.delete().stream())
                .filter(id -> !routineTaskIds.contains(id))
                .findFirst()
                .ifPresent(id -> {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, TASK_NOT_FOUND);
                });
    }

    private static void requireValidContent(RoutineTaskInput task) {
        if (task.name() == null || task.name().isBlank()) {
            throw badRequest(NAME_REQUIRED);
        }
        if (task.name().length() > MAX_TEXT_LENGTH) {
            throw badRequest(NAME_TOO_LONG);
        }
        if (task.description() != null && task.description().length() > MAX_TEXT_LENGTH) {
            throw badRequest(DESCRIPTION_TOO_LONG);
        }
        if (task.startTime() == null) {
            throw badRequest(START_REQUIRED);
        }
        if (task.durationMinutes() == null) {
            throw badRequest("durationMinutes is required.");
        }
        TaskTimeFunctions.requireValidDuration(task.durationMinutes());
    }

    private static void requireEachIdOnce(TaskChangesRequest request) {
        Set<UUID> seen = new HashSet<>();
        Stream.concat(request.update().stream().map(RoutineTaskInput::id), request.delete().stream())
                .forEach(id -> {
                    if (!seen.add(id)) {
                        throw badRequest(CHANGED_TWICE);
                    }
                });
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
