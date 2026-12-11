package com.tom.payment.routinemanager.funcs;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.tom.payment.routinemanager.dto.DayOutcomesView;
import com.tom.payment.routinemanager.dto.DayOutcomesView.Day;
import com.tom.payment.routinemanager.dto.DayOutcomesView.RoutineItem;
import com.tom.payment.routinemanager.dto.DayOutcomesView.Status;
import com.tom.payment.routinemanager.dto.DayOutcomesView.TaskRef;

/**
 * Outcome of each finished day, computed from the plan (specs/F020-activity-history, data-model §5):
 * done = task not marked undone (untouched counts as done), dropped = task marked not done. A day without tasks has no plan.
 */
public final class DayOutcomeRules {

    private DayOutcomeRules() {
    }

    /** The range that has outcomes: from {@code from} (not before {@code firstDay}) up to yesterday. Null when empty. */
    public static LocalDate[] effectiveRange(LocalDate from, LocalDate to, LocalDate firstDay, LocalDate today) {
        LocalDate start = firstDay != null && firstDay.isAfter(from) ? firstDay : from;
        LocalDate yesterday = today.minusDays(1);
        LocalDate end = to.isAfter(yesterday) ? yesterday : to;
        return start.isAfter(end) ? null : new LocalDate[] {start, end};
    }

    /**
     * @param rows the user's tasks with a date in the requested range, any order
     * @param firstDay the user's first local day; null = no lower bound
     */
    public static DayOutcomesView compute(LocalDate from, LocalDate to, LocalDate firstDay, LocalDate today,
            List<DayTaskRow> rows) {
        LocalDate[] range = effectiveRange(from, to, firstDay, today);
        if (range == null) {
            return new DayOutcomesView(from, to, List.of(), List.of());
        }
        LocalDate start = range[0];
        LocalDate end = range[1];

        Map<LocalDate, List<DayTaskRow>> byDate = new LinkedHashMap<>();
        rows.stream()
                .filter(row -> !row.date().isBefore(start) && !row.date().isAfter(end))
                .sorted(Comparator.comparing(DayTaskRow::date))
                .forEach(row -> byDate.computeIfAbsent(row.date(), d -> new ArrayList<>()).add(row));

        List<Day> days = new ArrayList<>();
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            List<DayTaskRow> tasks = byDate.getOrDefault(date, List.of());
            List<TaskRef> done = tasks.stream().filter(r -> TaskDoneRules.outcomeDone(r.completed())).map(DayOutcomeRules::ref).toList();
            List<TaskRef> dropped = tasks.stream().filter(r -> !TaskDoneRules.outcomeDone(r.completed())).map(DayOutcomeRules::ref).toList();
            days.add(new Day(date, tasks.isEmpty() ? Status.NO_PLAN : Status.PLANNED, done, dropped));
        }
        return new DayOutcomesView(start, end, days, routineItems(byDate));
    }

    private static TaskRef ref(DayTaskRow row) {
        return new TaskRef(row.name(), row.routineItemId());
    }

    private static List<RoutineItem> routineItems(Map<LocalDate, List<DayTaskRow>> byDate) {
        Map<UUID, int[]> counts = new LinkedHashMap<>();   // planned, done, dropped
        Map<UUID, String> names = new LinkedHashMap<>();
        // byDate is in date order, so the last name written is the latest one.
        byDate.values().forEach(tasks -> tasks.stream().filter(r -> r.routineItemId() != null).forEach(r -> {
            int[] c = counts.computeIfAbsent(r.routineItemId(), id -> new int[3]);
            c[0]++;
            c[TaskDoneRules.outcomeDone(r.completed()) ? 1 : 2]++;
            names.put(r.routineItemId(), r.name());
        }));
        return counts.entrySet().stream()
                .map(e -> new RoutineItem(e.getKey(), names.get(e.getKey()), e.getValue()[0], e.getValue()[1], e.getValue()[2]))
                .sorted(Comparator.comparingInt(RoutineItem::dropped).reversed().thenComparing(RoutineItem::name))
                .toList();
    }
}
