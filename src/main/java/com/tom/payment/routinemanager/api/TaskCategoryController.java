package com.tom.payment.routinemanager.api;

import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.tom.payment.routinemanager.config.CurrentUserGuard;
import com.tom.payment.routinemanager.dto.TaskCategoryRequest;
import com.tom.payment.routinemanager.dto.TaskCategoryView;
import com.tom.payment.routinemanager.service.TaskCategoryService;

import lombok.RequiredArgsConstructor;

/** Task categories (specs/F026-task-category, contracts/categories-api.md). Owner only. */
@RestController
@RequestMapping("/api/v1/users/{userId}/task-categories")
@RequiredArgsConstructor
public class TaskCategoryController {

    private final CurrentUserGuard currentUserGuard;
    private final TaskCategoryService categoryService;

    @Operation(summary = "List task categories")
    @GetMapping
    public List<TaskCategoryView> list(@PathVariable UUID userId) {
        currentUserGuard.requireUser(userId);
        return categoryService.list(userId).stream().map(TaskCategoryView::of).toList();
    }

    @Operation(summary = "Create task category")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TaskCategoryView create(@PathVariable UUID userId, @RequestBody TaskCategoryRequest request) {
        currentUserGuard.requireUser(userId);
        return TaskCategoryView.of(categoryService.create(userId, request));
    }

    @Operation(summary = "Update task category")
    @PutMapping("/{categoryId}")
    public TaskCategoryView update(@PathVariable UUID userId, @PathVariable UUID categoryId,
            @RequestBody TaskCategoryRequest request) {
        currentUserGuard.requireUser(userId);
        return TaskCategoryView.of(categoryService.update(userId, categoryId, request));
    }

    @Operation(summary = "Delete task category")
    @DeleteMapping("/{categoryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID userId, @PathVariable UUID categoryId) {
        currentUserGuard.requireUser(userId);
        categoryService.delete(userId, categoryId);
    }
}
