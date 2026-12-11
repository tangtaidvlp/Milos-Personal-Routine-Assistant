package com.tom.payment.routinemanager.dto;

import java.time.LocalTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.tom.payment.routinemanager.model.RoutineTaskTemplate;

/** One task of a default routine as the API returns it (same fields as before bug-0006). */
public record RoutineTaskView(UUID id, String name, @JsonFormat(pattern = "HH:mm") LocalTime startTime,
        String description, int durationMinutes, String color, Boolean overlay,
        @JsonFormat(pattern = "HH:mm") LocalTime endTime, UUID categoryId) {

    public static RoutineTaskView of(RoutineTaskTemplate t) {
        return new RoutineTaskView(t.getId(), t.getName(), t.getStartTime(), t.getDescription(),
                t.getDurationMinutes(), t.getColor(), t.getOverlay(), t.getEndTime(),
                t.getCategoryId());
    }
}
