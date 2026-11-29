package com.tom.payment.routinemanager.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Outcome of each finished day and per-routine-item counts (specs/F020-activity-history/contracts/activity-days-api.md). */
public record DayOutcomesView(LocalDate from, LocalDate to, List<Day> days, List<RoutineItem> routineItems) {

    public enum Status { PLANNED, NO_PLAN }

    public record TaskRef(String name, UUID routineItemId) {
    }

    public record Day(LocalDate date, Status status, List<TaskRef> done, List<TaskRef> dropped) {
    }

    public record RoutineItem(UUID routineItemId, String name, int planned, int done, int dropped) {
    }
}
