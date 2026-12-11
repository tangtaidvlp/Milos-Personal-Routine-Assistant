package com.tom.payment.routinemanager.funcs;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.tom.payment.routinemanager.config.NoticedProperties;
import com.tom.payment.routinemanager.dto.DayOutcomesView.Day;
import com.tom.payment.routinemanager.dto.DayOutcomesView.Status;
import com.tom.payment.routinemanager.dto.DayOutcomesView.TaskRef;
import com.tom.payment.routinemanager.model.NoticedKind;

/**
 * Finds the five patterns in the last 14 finished days (specs/F021-buddy-shared-context, research R7).
 * The newest 7 days are "this week", the 7 before them "last week".
 */
public final class NoticedPatternRules {

    public static final int WEEK = 7;

    /**
     * @param evidenceDates days the pattern rests on
     * @param minEvidence   how many of them must come after a clear for the item to return
     */
    public record Pattern(NoticedKind kind, String subjectKey, String subjectName,
                          List<LocalDate> evidenceDates, int minEvidence, String text) {
    }

    private NoticedPatternRules() {
    }

    /** @param buddyUndoneDates local date of each undo of Buddy's changes in the last 7 days, one entry per event */
    public static List<Pattern> detect(List<Day> allDays, List<LocalDate> buddyUndoneDates, NoticedProperties t) {
        List<Day> sorted = allDays.stream().sorted(Comparator.comparing(Day::date)).toList();
        int split = Math.max(0, sorted.size() - WEEK);
        List<Day> week = sorted.subList(split, sorted.size());
        List<Day> before = sorted.subList(Math.max(0, split - WEEK), split);
        Map<UUID, String> names = latestNames(sorted);

        List<Pattern> found = new ArrayList<>();
        itemPatterns(week, names, t, found);
        noPlan(week, t, found);
        completionChange(week, before, t, found);
        if (buddyUndoneDates.size() >= t.buddyUndone()) {
            found.add(new Pattern(NoticedKind.BUDDY_UNDONE, "ALL", null, buddyUndoneDates, t.buddyUndone(),
                    NoticedItemText.buddyUndone()));
        }
        return found;
    }

    private static void itemPatterns(List<Day> week, Map<UUID, String> names, NoticedProperties t, List<Pattern> out) {
        Map<UUID, List<LocalDate>> dropDays = new LinkedHashMap<>();
        Map<UUID, List<LocalDate>> doneDays = new LinkedHashMap<>();
        for (Day day : week) {
            ids(day.dropped()).forEach(id -> dropDays.computeIfAbsent(id, k -> new ArrayList<>()).add(day.date()));
            ids(day.done()).forEach(id -> doneDays.computeIfAbsent(id, k -> new ArrayList<>()).add(day.date()));
        }
        dropDays.forEach((id, dates) -> {
            if (dates.size() >= t.dropDays()) {
                out.add(new Pattern(NoticedKind.REPEATED_DROP, id.toString(), names.get(id), dates, t.dropDays(),
                        NoticedItemText.repeatedDrop(names.get(id), dates.size(), week.size())));
            }
        });
        doneDays.forEach((id, dates) -> {
            if (dates.size() >= t.alwaysDoneDays() && !dropDays.containsKey(id)) {
                out.add(new Pattern(NoticedKind.ALWAYS_DONE, id.toString(), names.get(id), dates, t.alwaysDoneDays(),
                        NoticedItemText.alwaysDone(names.get(id), dates.size())));
            }
        });
    }

    private static void noPlan(List<Day> week, NoticedProperties t, List<Pattern> out) {
        List<LocalDate> dates = week.stream().filter(d -> d.status() == Status.NO_PLAN).map(Day::date).toList();
        if (dates.size() >= t.noPlanDays()) {
            out.add(new Pattern(NoticedKind.NO_PLAN_DAYS, "ALL", null, dates, t.noPlanDays(),
                    NoticedItemText.noPlanDays(dates.size(), week.size())));
        }
    }

    private static void completionChange(List<Day> week, List<Day> before, NoticedProperties t, List<Pattern> out) {
        int planned = planned(week);
        int plannedBefore = planned(before);
        if (planned < t.completionMinTasks() || plannedBefore < t.completionMinTasks()) {
            return;
        }
        int now = percent(week, planned);
        int then = percent(before, plannedBefore);
        if (Math.abs(now - then) >= t.completionChangePoints()) {
            boolean up = now > then;
            out.add(new Pattern(NoticedKind.COMPLETION_CHANGE, up ? "UP" : "DOWN", null,
                    week.stream().map(Day::date).toList(), WEEK, NoticedItemText.completionChange(up, then, now)));
        }
    }

    private static int planned(List<Day> days) {
        return days.stream().mapToInt(d -> d.done().size() + d.dropped().size()).sum();
    }

    private static int percent(List<Day> days, int planned) {
        return (int) Math.round(100.0 * days.stream().mapToInt(d -> d.done().size()).sum() / planned);
    }

    private static List<UUID> ids(List<TaskRef> refs) {
        return refs.stream().map(TaskRef::routineItemId).filter(id -> id != null).distinct().toList();
    }

    /** The newest name of each routine item (days are oldest first). */
    private static Map<UUID, String> latestNames(List<Day> sorted) {
        Map<UUID, String> names = new HashMap<>();
        for (Day day : sorted) {
            day.done().forEach(r -> put(names, r));
            day.dropped().forEach(r -> put(names, r));
        }
        return names;
    }

    private static void put(Map<UUID, String> names, TaskRef ref) {
        if (ref.routineItemId() != null) {
            names.put(ref.routineItemId(), ref.name());
        }
    }
}
