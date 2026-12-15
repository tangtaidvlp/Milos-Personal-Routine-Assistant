package com.tom.payment.routinemanager.api;

import io.swagger.v3.oas.annotations.Operation;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.tom.payment.routinemanager.config.CurrentUserGuard;
import com.tom.payment.routinemanager.dto.DailyRoutineView;
import com.tom.payment.routinemanager.dto.DailyTaskView;
import com.tom.payment.routinemanager.dto.TaskChangesRequest;
import com.tom.payment.routinemanager.dto.TaskChangesResult;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.DailyTask;
import com.tom.payment.routinemanager.service.DailyRoutineService;
import com.tom.payment.routinemanager.service.RoutineViewService;
import com.tom.payment.routinemanager.service.UserTimeService;

@RestController
@RequestMapping("/api/routine-manager")
public class DailyRoutineController {

    private final DailyRoutineService dailyRoutineService;
    private final RoutineViewService views;
    private final UserTimeService userTimeService;
    private final CurrentUserGuard userGuard;

    public DailyRoutineController(DailyRoutineService dailyRoutineService, RoutineViewService views,
            UserTimeService userTimeService, CurrentUserGuard userGuard) {
        this.dailyRoutineService = dailyRoutineService;
        this.views = views;
        this.userTimeService = userTimeService;
        this.userGuard = userGuard;
    }

    /** Reset day (specs/F012): the day's tasks become a fresh copy of its default routine. 400 for a past day. */
    @Operation(summary = "Reset daily routine")
    @PostMapping("/daily-routine/{userId}/{date}/reset")
    public ResponseEntity<Void> resetDailyRoutine(
            @PathVariable UUID userId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        dailyRoutineService.resetToDefault(userGuard.requireUser(userId), date);
        return ResponseEntity.noContent().build();
    }

    /** Undo/redo step (specs/.done.F018-undo-action/contracts/task-changes-api.md): delete, update, create in one transaction. */
    @Operation(summary = "Apply daily routine changes")
    @PostMapping("/daily-routine/{userId}/{date}/task-changes")
    public ResponseEntity<TaskChangesResult> applyTaskChanges(
            @PathVariable UUID userId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestBody TaskChangesRequest request) {
        List<UUID> createdIds = dailyRoutineService.applyTaskChanges(userGuard.requireUser(userId), date, request);
        return ResponseEntity.ok(new TaskChangesResult(createdIds));
    }

    @Operation(summary = "Add daily tasks")
    @PostMapping("/daily-routine/{routineId}/tasks")
    public ResponseEntity<List<DailyTaskView>> addDailyTasks(
            @PathVariable UUID routineId,
            @RequestBody List<DailyTask> tasks) {
        return ResponseEntity.ok(views.addDailyTasks(routineId, tasks));
    }

    @Operation(summary = "Update daily tasks")
    @PutMapping("/daily-routine/tasks")
    public ResponseEntity<List<DailyTaskView>> updateDailyTasks(
            @RequestBody List<DailyTask> tasksDetails) {
        return ResponseEntity.ok(views.updateDailyTasks(tasksDetails));
    }

    @Operation(summary = "Delete daily tasks")
    @DeleteMapping("/daily-routine/tasks")
    public ResponseEntity<Void> deleteDailyTasks(@RequestParam List<UUID> taskIds) {
        dailyRoutineService.deleteDailyTasks(taskIds, ActivityActor.USER);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Get daily routine")
    @GetMapping("/daily-routine/{userId}")
    public ResponseEntity<DailyRoutineView> getDailyRoutineOrCreateIfNewAccount(
            @PathVariable UUID userId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {

        LocalDate targetDate = (date != null) ? date : userTimeService.today(userId);
        return ResponseEntity.ok(views.getOrCreateDailyRoutine(userId, targetDate));
    }

    @Operation(summary = "Ensure daily routine")
    @PostMapping("/daily-routine/{userId}")
    public ResponseEntity<DailyRoutineView> ensureDailyRoutine(
            @PathVariable UUID userId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {

        return ResponseEntity.ok(views.ensureDailyRoutine(userId, date));
    }
}
