package com.tom.payment.routinemanager.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.tom.payment.routinemanager.model.DailyRoutine;

/** A day's plan with its tasks as the API returns it (same fields as before bug-0006). */
public record DailyRoutineView(UUID id, LocalDate date, List<DailyTaskView> tasks, String nextColor) {

    public static DailyRoutineView of(DailyRoutine r) {
        return new DailyRoutineView(r.getId(), r.getDate(),
                r.getTasks().stream().map(DailyTaskView::of).toList(), r.getNextColor());
    }
}
