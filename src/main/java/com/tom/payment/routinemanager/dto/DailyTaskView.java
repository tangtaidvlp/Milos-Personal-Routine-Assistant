package com.tom.payment.routinemanager.dto;

import java.time.LocalTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.tom.payment.routinemanager.model.DailyTask;

/** One task of a day as the API returns it (same fields as before bug-0006). */
public record DailyTaskView(UUID id, String name, String description, @JsonFormat(pattern = "HH:mm") LocalTime startTime,
        int durationMinutes, Boolean completed, String color, Boolean overlay,
        @JsonFormat(pattern = "HH:mm") LocalTime endTime, UUID categoryId,
        UUID todoId) {

    public static DailyTaskView of(DailyTask t) {
        return new DailyTaskView(t.getId(), t.getName(), t.getDescription(), t.getStartTime(), t.getDurationMinutes(),
                t.getCompleted(), t.getColor(), t.getOverlay(), t.getEndTime(),
                t.getCategoryId(), t.getTodoId());
    }
}
