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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.tom.payment.routinemanager.config.CurrentUserGuard;
import com.tom.payment.routinemanager.config.LessonProperties;
import com.tom.payment.routinemanager.dto.LessonListView;
import com.tom.payment.routinemanager.dto.LessonRequest;
import com.tom.payment.routinemanager.dto.LessonView;
import com.tom.payment.routinemanager.service.LessonService;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;

/**
 * Self lessons (specs/F029-self-lessons, contracts/lessons-api.md).
 * {@link CurrentUserGuard}: 404 for an unknown user, 403 when the signed-in user is someone else.
 */
@RestController
@RequestMapping("/api/v1/users/{userId}/lessons")
@RequiredArgsConstructor
public class LessonController {

    private final CurrentUserGuard currentUserGuard;
    private final LessonService lessonService;
    private final LessonProperties properties;

    @Operation(summary = "List lessons, newest first")
    @GetMapping
    public LessonListView list(@PathVariable UUID userId) {
        currentUserGuard.requireUser(userId);
        return new LessonListView(lessonService.list(userId).stream().map(LessonView::of).toList(), properties.maxPerUser());
    }

    @Operation(summary = "Create lesson")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LessonView create(@PathVariable UUID userId, @RequestBody LessonRequest request) {
        currentUserGuard.requireUser(userId);
        return LessonView.of(lessonService.create(userId, request));
    }

    @Operation(summary = "Update lesson")
    @PutMapping("/{lessonId}")
    public LessonView update(@PathVariable UUID userId, @PathVariable UUID lessonId, @RequestBody LessonRequest request) {
        currentUserGuard.requireUser(userId);
        return LessonView.of(lessonService.update(userId, lessonId, request));
    }

    @Operation(summary = "Delete lesson")
    @DeleteMapping("/{lessonId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID userId, @PathVariable UUID lessonId) {
        currentUserGuard.requireUser(userId);
        lessonService.delete(userId, lessonId);
    }
}
