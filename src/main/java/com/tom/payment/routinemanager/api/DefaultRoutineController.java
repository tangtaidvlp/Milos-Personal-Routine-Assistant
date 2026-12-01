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
import com.tom.payment.routinemanager.dto.DefaultRoutineView;
import com.tom.payment.routinemanager.dto.RoutineTaskView;
import com.tom.payment.routinemanager.dto.TaskChangesRequest;
import com.tom.payment.routinemanager.dto.TaskChangesResult;
import com.tom.payment.routinemanager.model.DefaultRoutine;
import com.tom.payment.routinemanager.model.RoutineTaskTemplate;
import com.tom.payment.routinemanager.service.DefaultRoutineService;
import com.tom.payment.routinemanager.service.RoutineViewService;

@RestController
@RequestMapping("/api/v1/default-routine")
public class DefaultRoutineController {

    private final DefaultRoutineService routineService;
    private final RoutineViewService views;
    private final CurrentUserGuard userGuard;

    public DefaultRoutineController(DefaultRoutineService routineService, RoutineViewService views,
            CurrentUserGuard userGuard) {
        this.routineService = routineService;
        this.views = views;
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
    public ResponseEntity<List<RoutineTaskView>> addDefaultTasks(
            @PathVariable UUID routineId,
            @RequestBody List<RoutineTaskTemplate> tasks) {
        return ResponseEntity.ok(views.addDefaultTasks(routineId, tasks));
    }

    @PutMapping("/tasks")
    public ResponseEntity<List<RoutineTaskView>> updateDefaultTasks(
            @RequestBody List<RoutineTaskTemplate> tasksDetails) {
        return ResponseEntity.ok(views.updateDefaultTasks(tasksDetails));
    }

    @DeleteMapping("/tasks")
    public ResponseEntity<Void> deleteDefaultTasks(@RequestParam List<UUID> taskIds) {
        routineService.deleteDefaultTasks(taskIds);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/users/{userId}")
    public ResponseEntity<DefaultRoutineView> getDefaultRoutineForUser(
            @PathVariable UUID userId,
            @RequestParam(name = "type", defaultValue = "DAILY") DefaultRoutine.RoutineTypeEnum type) {
        // type=WEEKEND creates an empty weekend routine if missing (contracts/default-routine-api.md).
        return ResponseEntity.ok(views.getOrCreateDefaultRoutine(userId, type));
    }

    @PostMapping("/users/{userId}")
    public ResponseEntity<DefaultRoutineView> createDefaultRoutine(
            @PathVariable UUID userId,
            @RequestBody DefaultRoutine defaultRoutine) {
        return ResponseEntity.ok(views.createDefaultRoutine(userId, defaultRoutine));
    }

    @PutMapping("/{id}")
    public ResponseEntity<DefaultRoutineView> updateDefaultRoutine(
            @PathVariable UUID id,
            @RequestBody DefaultRoutine defaultRoutine) {
        return ResponseEntity.ok(views.updateDefaultRoutine(id, defaultRoutine));
    }
}
