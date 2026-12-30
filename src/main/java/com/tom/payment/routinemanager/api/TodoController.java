package com.tom.payment.routinemanager.api;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.config.CurrentUserGuard;
import com.tom.payment.routinemanager.dto.TodoDonePage;
import com.tom.payment.routinemanager.dto.TodoDoneRequest;
import com.tom.payment.routinemanager.dto.TodoListView;
import com.tom.payment.routinemanager.dto.TodoRequest;
import com.tom.payment.routinemanager.dto.TodoScheduleRequest;
import com.tom.payment.routinemanager.dto.TodoView;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.service.TodoScheduleService;
import com.tom.payment.routinemanager.service.TodoService;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;

/**
 * To-do list (specs/F030-todo-list, contracts/todos-api.md).
 * {@link CurrentUserGuard}: 404 for an unknown user, 403 when the signed-in user is someone else.
 */
@RestController
@RequestMapping("/api/v1/users/{userId}/todos")
@RequiredArgsConstructor
public class TodoController {

    private final CurrentUserGuard currentUserGuard;
    private final TodoService todoService;
    private final TodoScheduleService todoScheduleService;

    @Operation(summary = "List open to-dos, newest first")
    @GetMapping
    public TodoListView list(@PathVariable UUID userId) {
        currentUserGuard.requireUser(userId);
        return todoService.list(userId);
    }

    @Operation(summary = "List done to-dos, last completed first")
    @GetMapping("/done")
    public TodoDonePage done(@PathVariable UUID userId, @RequestParam(defaultValue = "0") int page) {
        currentUserGuard.requireUser(userId);
        return todoService.done(userId, page);
    }

    @Operation(summary = "Get to-do")
    @GetMapping("/{todoId}")
    public TodoView get(@PathVariable UUID userId, @PathVariable UUID todoId) {
        currentUserGuard.requireUser(userId);
        return todoService.get(userId, todoId);
    }

    @Operation(summary = "Create to-do")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TodoView create(@PathVariable UUID userId, @RequestBody TodoRequest request) {
        currentUserGuard.requireUser(userId);
        return todoService.create(userId, request);
    }

    @Operation(summary = "Replace to-do")
    @PutMapping("/{todoId}")
    public TodoView replace(@PathVariable UUID userId, @PathVariable UUID todoId, @RequestBody TodoRequest request) {
        currentUserGuard.requireUser(userId);
        return todoService.replace(userId, todoId, request);
    }

    @Operation(summary = "Tick or untick to-do")
    @PutMapping("/{todoId}/done")
    public TodoView setDone(@PathVariable UUID userId, @PathVariable UUID todoId, @RequestBody TodoDoneRequest request) {
        currentUserGuard.requireUser(userId);
        if (request.done() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "done is required.");
        }
        return todoService.setDone(userId, todoId, request.done(), ActivityActor.USER);
    }

    @Operation(summary = "Put to-do on the timeline")
    @PutMapping("/{todoId}/schedule")
    public TodoView schedule(@PathVariable UUID userId, @PathVariable UUID todoId,
            @RequestBody TodoScheduleRequest request) {
        User user = currentUserGuard.requireUser(userId);
        return todoScheduleService.schedule(user, todoId, request.date(), request.startTime(), ActivityActor.USER);
    }

    @Operation(summary = "Take to-do off the timeline")
    @DeleteMapping("/{todoId}/schedule")
    public TodoView unschedule(@PathVariable UUID userId, @PathVariable UUID todoId) {
        User user = currentUserGuard.requireUser(userId);
        return todoScheduleService.unschedule(user, todoId, ActivityActor.USER);
    }

    @Operation(summary = "Delete to-do")
    @DeleteMapping("/{todoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID userId, @PathVariable UUID todoId) {
        currentUserGuard.requireUser(userId);
        todoService.delete(userId, todoId);
    }
}
