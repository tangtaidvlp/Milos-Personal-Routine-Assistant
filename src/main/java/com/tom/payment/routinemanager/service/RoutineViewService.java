package com.tom.payment.routinemanager.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tom.payment.routinemanager.dto.DailyRoutineView;
import com.tom.payment.routinemanager.dto.DailyTaskView;
import com.tom.payment.routinemanager.dto.DefaultRoutineView;
import com.tom.payment.routinemanager.dto.RoutineTaskView;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.DailyTask;
import com.tom.payment.routinemanager.model.DefaultRoutine;
import com.tom.payment.routinemanager.model.RoutineTaskTemplate;

import lombok.RequiredArgsConstructor;

/**
 * Runs the routine services and builds the response DTOs in the same transaction, so lazy task lists
 * are read while the session is open (open-in-view is off in prod, bug-0006).
 */
@Service
@Transactional
@RequiredArgsConstructor
public class RoutineViewService {

    private final DefaultRoutineService defaultRoutines;
    private final DailyRoutineService dailyRoutines;

    public List<RoutineTaskView> addDefaultTasks(UUID routineId, List<RoutineTaskTemplate> tasks) {
        return defaultRoutines.addDefaultTasks(routineId, tasks).stream().map(RoutineTaskView::of).toList();
    }

    public List<RoutineTaskView> updateDefaultTasks(List<RoutineTaskTemplate> tasks) {
        return defaultRoutines.updateDefaultTasks(tasks).stream().map(RoutineTaskView::of).toList();
    }

    public DefaultRoutineView getOrCreateDefaultRoutine(UUID userId, DefaultRoutine.RoutineTypeEnum type) {
        return DefaultRoutineView.of(defaultRoutines.getOrCreateDefaultRoutine(userId, type));
    }

    public DefaultRoutineView createDefaultRoutine(UUID userId, DefaultRoutine routine) {
        return DefaultRoutineView.of(defaultRoutines.createDefaultRoutine(userId, routine));
    }

    public DefaultRoutineView updateDefaultRoutine(UUID id, DefaultRoutine routine) {
        return DefaultRoutineView.of(defaultRoutines.updateDefaultRoutine(id, routine));
    }

    public List<DailyTaskView> addDailyTasks(UUID routineId, List<DailyTask> tasks) {
        return dailyRoutines.addDailyTasks(routineId, tasks, ActivityActor.USER).stream().map(DailyTaskView::of).toList();
    }

    public List<DailyTaskView> updateDailyTasks(List<DailyTask> tasks) {
        return dailyRoutines.updateDailyTasks(tasks, ActivityActor.USER).stream().map(DailyTaskView::of).toList();
    }

    public DailyRoutineView getOrCreateDailyRoutine(UUID userId, LocalDate date) {
        return DailyRoutineView.of(dailyRoutines.getOrCreateDailyRoutine(userId, date));
    }

    public DailyRoutineView ensureDailyRoutine(UUID userId, LocalDate date) {
        return DailyRoutineView.of(dailyRoutines.ensureDailyRoutine(userId, date));
    }
}
