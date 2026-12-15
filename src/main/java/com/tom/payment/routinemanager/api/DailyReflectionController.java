package com.tom.payment.routinemanager.api;

import io.swagger.v3.oas.annotations.Operation;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.funcs.TimeOfDay;
import com.tom.payment.routinemanager.config.CurrentUserGuard;
import com.tom.payment.routinemanager.config.ReflectionProperties;
import com.tom.payment.routinemanager.dto.ReflectionTaskInput;
import com.tom.payment.routinemanager.dto.ReflectionView;
import com.tom.payment.routinemanager.service.reflection.ReflectionFeedbackService;
import com.tom.payment.routinemanager.service.reflection.ReflectionService;

import lombok.RequiredArgsConstructor;

/**
 * Daily reflection: what really happened vs the plan
 * (specs/.done.F007-reflection/contracts/reflection-api.md). Every response is a ReflectionView.
 */
@RestController
@RequestMapping("/api/routine-manager/daily-reflection/{userId}/{date}")
@RequiredArgsConstructor
public class DailyReflectionController {

    private final ReflectionService reflectionService;
    private final ReflectionFeedbackService feedbackService;
    private final CurrentUserGuard userGuard;
    private final ReflectionProperties reflectionProperties;

    /** F024: while Reflection is off every endpoint is 404, before the user or the date is looked at. */
    private void requireEnabled() {
        if (!reflectionProperties.enabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Reflection is not available");
        }
    }

    /** Read only: never creates a reflection or a plan. */
    @Operation(summary = "Get daily reflection")
    @GetMapping
    public ReflectionView get(@PathVariable UUID userId,
                              @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        requireEnabled();
        return reflectionService.getView(userGuard.requireUser(userId), date);
    }

    /** Create-or-get; copies the plan once. 400 for a future date. */
    @Operation(summary = "Create daily reflection")
    @PostMapping
    public ReflectionView ensure(@PathVariable UUID userId,
                                 @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        requireEnabled();
        return reflectionService.ensure(userGuard.requireUser(userId), date);
    }

    @Operation(summary = "Add reflection tasks")
    @PostMapping("/tasks")
    public ReflectionView addTasks(@PathVariable UUID userId,
                                   @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                   @RequestBody List<ReflectionTaskInput> tasks) {
        requireEnabled();
        return reflectionService.addTasks(userGuard.requireUser(userId), date, tasks);
    }

    @Operation(summary = "Update reflection tasks")
    @PutMapping("/tasks")
    public ReflectionView updateTasks(@PathVariable UUID userId,
                                      @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                      @RequestBody List<ReflectionTaskInput> tasks) {
        requireEnabled();
        return reflectionService.updateTasks(userGuard.requireUser(userId), date, tasks);
    }

    @Operation(summary = "Delete reflection tasks")
    @DeleteMapping("/tasks")
    public ReflectionView deleteTasks(@PathVariable UUID userId,
                                      @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                      @RequestParam List<UUID> taskIds) {
        requireEnabled();
        return reflectionService.deleteTasks(userGuard.requireUser(userId), date, taskIds);
    }

    /** Buddy's encouraging note; 503 if Buddy is unavailable (earlier note kept). */
    @Operation(summary = "Get Buddy reflection feedback")
    @PostMapping("/feedback")
    public ReflectionView feedback(@PathVariable UUID userId,
                                   @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                   @RequestParam(required = false) String localTime) {
        requireEnabled();
        // F015: the user's local time shapes Buddy's tone; a missing or malformed value is ignored.
        return feedbackService.generate(userGuard.requireUser(userId), date, TimeOfDay.parse(localTime).orElse(null));
    }
}
