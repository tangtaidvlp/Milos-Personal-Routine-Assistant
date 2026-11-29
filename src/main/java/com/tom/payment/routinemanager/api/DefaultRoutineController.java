package com.tom.payment.routinemanager.api;

import java.util.List;
import java.util.UUID;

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
import com.tom.payment.routinemanager.model.DefaultRoutine;
import com.tom.payment.routinemanager.model.RoutineTaskTemplate;
import com.tom.payment.routinemanager.service.DefaultRoutineService;

@RestController
@RequestMapping("/api/v1/default-routine")
public class DefaultRoutineController {

    private final DefaultRoutineService routineService;
    private final CurrentUserGuard userGuard;

    public DefaultRoutineController(DefaultRoutineService routineService, CurrentUserGuard userGuard) {
        this.routineService = routineService;
        this.userGuard = userGuard;
    }

    /** Copy Weekday to Weekend (specs/F012): the Weekend routine's tasks become copies of the Weekday ones. */
    @PostMapping("/users/{userId}/copy-weekday-to-weekend")
    public ResponseEntity<Void> copyWeekdayToWeekend(@PathVariable UUID userId) {
        routineService.copyWeekdayToWeekend(userGuard.requireUser(userId));
        return ResponseEntity.noContent().build();
    }

    /** Undo/redo step (specs/.done.F018-undo-action/contracts/task-changes-api.md): delete, update, create in one transaction. */
    @PostMapping("/users/{userId}/task-changes")
    public ResponseEntity<TaskChangesResult> applyTaskChanges(
            @PathVariable UUID userId,
            @RequestParam(name = "type", defaultValue = "DAILY") DefaultRoutine.RoutineTypeEnum type,
            @RequestBody TaskChangesRequest request) {
        List<UUID> createdIds = routineService.applyTaskChanges(userGuard.requireUser(userId), type, request);
        return ResponseEntity.ok(new TaskChangesResult(createdIds));
    }

    @PostMapping("/{routineId}/tasks")
    public ResponseEntity<List<RoutineTaskTemplate>> addDefaultTasks(
            @PathVariable UUID routineId,
            @RequestBody List<RoutineTaskTemplate> tasks) {
        List<RoutineTaskTemplate> createdTasks = routineService.addDefaultTasks(routineId, tasks);
        return ResponseEntity.ok(createdTasks);
    }

    @PutMapping("/tasks")
    public ResponseEntity<List<RoutineTaskTemplate>> updateDefaultTasks(
            @RequestBody List<RoutineTaskTemplate> tasksDetails) {
        List<RoutineTaskTemplate> updatedTasks = routineService.updateDefaultTasks(tasksDetails);
        return ResponseEntity.ok(updatedTasks);
    }

    @DeleteMapping("/tasks")
    public ResponseEntity<Void> deleteDefaultTasks(@RequestParam List<UUID> taskIds) {
        routineService.deleteDefaultTasks(taskIds);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/users/{userId}")
    public ResponseEntity<DefaultRoutine> getDefaultRoutineForUser(
            @PathVariable UUID userId,
            @RequestParam(name = "type", defaultValue = "DAILY") DefaultRoutine.RoutineTypeEnum type) {
        // type=WEEKEND creates an empty weekend routine if missing (contracts/default-routine-api.md).
        DefaultRoutine routine = routineService.getOrCreateDefaultRoutine(userId, type);
        return ResponseEntity.ok(routine);
    }

    @PostMapping("/users/{userId}")
    public ResponseEntity<DefaultRoutine> createDefaultRoutine(
            @PathVariable UUID userId,
            @RequestBody DefaultRoutine defaultRoutine) {
        DefaultRoutine createdRoutine = routineService.createDefaultRoutine(userId, defaultRoutine);
        return ResponseEntity.ok(createdRoutine);
    }

    @PutMapping("/{id}")
    public ResponseEntity<DefaultRoutine> updateDefaultRoutine(
            @PathVariable UUID id,
            @RequestBody DefaultRoutine defaultRoutine) {
        DefaultRoutine updatedRoutine = routineService.updateDefaultRoutine(id, defaultRoutine);
        return ResponseEntity.ok(updatedRoutine);
    }
}
