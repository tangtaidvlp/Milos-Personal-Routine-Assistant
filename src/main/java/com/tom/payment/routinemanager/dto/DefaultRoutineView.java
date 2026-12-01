package com.tom.payment.routinemanager.dto;

import java.util.List;
import java.util.UUID;

import com.tom.payment.routinemanager.model.DefaultRoutine;

/** A default routine with its tasks as the API returns it (same fields as before bug-0006). */
public record DefaultRoutineView(UUID id, String name, DefaultRoutine.RoutineTypeEnum routineType,
        List<RoutineTaskView> tasks, String nextColor) {

    public static DefaultRoutineView of(DefaultRoutine r) {
        return new DefaultRoutineView(r.getId(), r.getName(), r.getRoutineType(),
                r.getTasks().stream().map(RoutineTaskView::of).toList(), r.getNextColor());
    }
}
