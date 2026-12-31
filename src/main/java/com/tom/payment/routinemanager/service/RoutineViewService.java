package com.tom.payment.routinemanager.service;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.config.CurrentUserGuard;
import com.tom.payment.routinemanager.dto.DailyRoutineView;
import com.tom.payment.routinemanager.dto.DailyTaskView;
import com.tom.payment.routinemanager.dto.DefaultRoutineView;
import com.tom.payment.routinemanager.dto.RoutineTaskView;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.DailyTask;
import com.tom.payment.routinemanager.model.DefaultRoutine;
import com.tom.payment.routinemanager.model.RoutineTaskTemplate;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.DailyRoutineRepository;
import com.tom.payment.routinemanager.repository.DailyTaskRepository;
import com.tom.payment.routinemanager.repository.DefaultRoutineRepository;
import com.tom.payment.routinemanager.repository.RoutineTaskTemplateRepository;

import lombok.RequiredArgsConstructor;

/**
 * Runs the routine services and builds the response DTOs in the same transaction, so lazy task lists
 * are read while the session is open (open-in-view is off in prod, bug-0006). It also refuses other users'
 * ids (B021): the services below trust their caller, because Buddy and the to-dos scope by user themselves.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class RoutineViewService {

    private final DefaultRoutineService defaultRoutines;
    private final DailyRoutineService dailyRoutines;
    private final CurrentUserGuard userGuard;
    private final DefaultRoutineRepository defaultRoutineRepository;
    private final DailyRoutineRepository dailyRoutineRepository;
    private final RoutineTaskTemplateRepository routineTaskTemplateRepository;
    private final DailyTaskRepository dailyTaskRepository;

    public List<RoutineTaskView> addDefaultTasks(UUID routineId, List<RoutineTaskTemplate> tasks) {
        requireOwnDefaultRoutine(routineId);
        return defaultRoutines.addDefaultTasks(routineId, tasks).stream().map(RoutineTaskView::of).toList();
    }

    public List<RoutineTaskView> updateDefaultTasks(List<RoutineTaskTemplate> tasks) {
        requireOwnDefaultTasks(tasks.stream().map(RoutineTaskTemplate::getId).toList());
        return defaultRoutines.updateDefaultTasks(tasks).stream().map(RoutineTaskView::of).toList();
    }

    public DefaultRoutineView getOrCreateDefaultRoutine(UUID userId, DefaultRoutine.RoutineTypeEnum type) {
        userGuard.requireUser(userId);
        return DefaultRoutineView.of(defaultRoutines.getOrCreateDefaultRoutine(userId, type));
    }

    public DefaultRoutineView createDefaultRoutine(UUID userId, DefaultRoutine routine) {
        userGuard.requireUser(userId);
        return DefaultRoutineView.of(defaultRoutines.createDefaultRoutine(userId, routine));
    }

    public DefaultRoutineView updateDefaultRoutine(UUID id, DefaultRoutine routine) {
        requireOwnDefaultRoutine(id);
        return DefaultRoutineView.of(defaultRoutines.updateDefaultRoutine(id, routine));
    }

    public List<DailyTaskView> addDailyTasks(UUID routineId, List<DailyTask> tasks) {
        requireOwnDailyRoutine(routineId);
        return dailyRoutines.addDailyTasks(routineId, tasks, ActivityActor.USER).stream().map(DailyTaskView::of).toList();
    }

    public List<DailyTaskView> updateDailyTasks(List<DailyTask> tasks) {
        requireOwnDailyTasks(tasks.stream().map(DailyTask::getId).toList());
        return dailyRoutines.updateDailyTasks(tasks, ActivityActor.USER).stream().map(DailyTaskView::of).toList();
    }

    public DailyRoutineView getOrCreateDailyRoutine(UUID userId, LocalDate date) {
        userGuard.requireUser(userId);
        return DailyRoutineView.of(dailyRoutines.getOrCreateDailyRoutine(userId, date));
    }

    public DailyRoutineView ensureDailyRoutine(UUID userId, LocalDate date) {
        userGuard.requireUser(userId);
        return DailyRoutineView.of(dailyRoutines.ensureDailyRoutine(userId, date));
    }

    /** Already deleted ids are skipped: a stale board may delete a task twice. */
    public void deleteDefaultTasks(List<UUID> taskIds) {
        requireOwners(routineTaskTemplateRepository.findAllById(taskIds), RoutineViewService::ownerOf);
        defaultRoutines.deleteDefaultTasks(taskIds);
    }

    /** Already deleted ids are skipped, as above. */
    public void deleteDailyTasks(List<UUID> taskIds) {
        requireOwners(dailyTaskRepository.findAllById(taskIds), RoutineViewService::ownerOf);
        dailyRoutines.deleteDailyTasks(taskIds, ActivityActor.USER);
    }

    private void requireOwnDefaultRoutine(UUID routineId) {
        userGuard.requireUser(defaultRoutineRepository.findById(routineId)
                .orElseThrow(() -> notFound("Routine not found")).getUser().getId());
    }

    private void requireOwnDailyRoutine(UUID routineId) {
        userGuard.requireUser(dailyRoutineRepository.findById(routineId)
                .orElseThrow(() -> notFound("Routine not found")).getUser().getId());
    }

    private void requireOwnDefaultTasks(List<UUID> taskIds) {
        requireOwnTasks(taskIds, routineTaskTemplateRepository, RoutineViewService::ownerOf);
    }

    private void requireOwnDailyTasks(List<UUID> taskIds) {
        requireOwnTasks(taskIds, dailyTaskRepository, RoutineViewService::ownerOf);
    }

    /** Checks the whole batch before anything changes: every id exists and every owner is the caller. */
    private <T> void requireOwnTasks(List<UUID> taskIds, JpaRepository<T, UUID> repository, Function<T, User> ownerOf) {
        Set<UUID> ids = new HashSet<>(taskIds);
        if (ids.contains(null)) {
            throw notFound("Task not found");
        }
        List<T> tasks = repository.findAllById(ids);
        if (tasks.size() < ids.size()) {
            throw notFound("Task not found");
        }
        requireOwners(tasks, ownerOf);
    }

    private <T> void requireOwners(List<T> tasks, Function<T, User> ownerOf) {
        tasks.stream().map(task -> ownerOf.apply(task).getId()).distinct().forEach(userGuard::requireUser);
    }

    private static User ownerOf(RoutineTaskTemplate task) {
        return task.getDefaultRoutine().getUser();
    }

    private static User ownerOf(DailyTask task) {
        return task.getDailyRoutine().getUser();
    }

    private static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
