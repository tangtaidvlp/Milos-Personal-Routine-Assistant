package com.tom.payment.routinemanager.funcs;

import java.time.LocalDate;
import java.util.UUID;

/** One daily task as the day outcome rules see it (query projection of {@code DailyTaskRepository}). */
public record DayTaskRow(LocalDate date, String name, Boolean completed, UUID routineItemId,
        int durationMinutes, UUID categoryId) {
}
