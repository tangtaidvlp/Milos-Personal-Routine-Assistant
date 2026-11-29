package com.tom.payment.routinemanager.api;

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
import com.tom.payment.routinemanager.dto.TaskChangesRequest;
import com.tom.payment.routinemanager.dto.TaskChangesResult;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.DailyRoutine;
import com.tom.payment.routinemanager.model.DailyTask;
import com.tom.payment.routinemanager.service.DailyRoutineService;
import com.tom.payment.routinemanager.service.UserTimeService;

@RestController
@RequestMapping("/api/routine-manager")
public class DailyRoutineController {

    private final DailyRoutineService dailyRoutineService;
    private final UserTimeService userTimeService;
    private final CurrentUserGuard userGuard;

    public DailyRoutineController(DailyRoutineService dailyRoutineService, UserTimeService userTimeService,
            CurrentUserGuard userGuard) {
        this.dailyRoutineService = dailyRoutineService;
        this.userTimeService = userTimeService;
        this.userGuard = userGuard;
    }

    /** Reset day (specs/F012): the day's tasks become a fresh copy of its default routine. 400 for a past day. */
    @PostMapping("/daily-routine/{userId}/{date}/reset")
    public ResponseEntity<Void> resetDailyRoutine(
            @PathVariable UUID userId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        dailyRoutineService.resetToDefault(userGuard.requireUser(userId), date);
        return ResponseEntity.noContent().build();
    }

    /** Undo/redo step (specs/.done.F018-undo-action/contracts/task-changes-api.md): delete, update, create in one transaction. */
    @PostMapping("/daily-routine/{userId}/{date}/task-changes")
    public ResponseEntity<TaskChangesResult> applyTaskChanges(
            @PathVariable UUID userId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestBody TaskChangesRequest request) {
        List<UUID> createdIds = dailyRoutineService.applyTaskChanges(userGuard.requireUser(userId), date, request);
        return ResponseEntity.ok(new TaskChangesResult(createdIds));
    }

    @PostMapping("/daily-routine/{routineId}/tasks")
    public ResponseEntity<List<DailyTask>> addDailyTasks(
            @PathVariable UUID routineId,
            @RequestBody List<DailyTask> tasks) {
        List<DailyTask> createdTasks = dailyRoutineService.addDailyTasks(routineId, tasks, ActivityActor.USER);
        return ResponseEntity.ok(createdTasks);
    }

    @PutMapping("/daily-routine/tasks")
    public ResponseEntity<List<DailyTask>> updateDailyTasks(
            @RequestBody List<DailyTask> tasksDetails) {
        List<DailyTask> updatedTasks = dailyRoutineService.updateDailyTasks(tasksDetails, ActivityActor.USER);
        return ResponseEntity.ok(updatedTasks);
    }

    @DeleteMapping("/daily-routine/tasks")
    public ResponseEntity<Void> deleteDailyTasks(@RequestParam List<UUID> taskIds) {
        dailyRoutineService.deleteDailyTasks(taskIds, ActivityActor.USER);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/daily-routine/{userId}")
    public ResponseEntity<DailyRoutine> getDailyRoutineOrCreateIfNewAccount(
            @PathVariable UUID userId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {

        LocalDate targetDate = (date != null) ? date : userTimeService.today(userId);
        DailyRoutine dailyRoutine = dailyRoutineService.getOrCreateDailyRoutine(userId, targetDate);
        return ResponseEntity.ok(dailyRoutine);
    }

    @PostMapping("/daily-routine/{userId}")
    public ResponseEntity<DailyRoutine> ensureDailyRoutine(
            @PathVariable UUID userId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {

        DailyRoutine dailyRoutine = dailyRoutineService.ensureDailyRoutine(userId, date);
        return ResponseEntity.ok(dailyRoutine);
    }
}
