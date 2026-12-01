package com.tom.payment.routinemanager.funcs;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;

import com.tom.payment.routinemanager.dto.DayOutcomesView;
import com.tom.payment.routinemanager.funcs.CheckInFacts.TaskAt;

/** The rules that turn a user's data into {@link CheckInFacts} (F023, research R3 and R4). Pure. */
public final class CheckInRules {

    private static final int TODAY_TASKS = 3;

    private CheckInRules() {
    }

    /**
     * @param createdOn    the local date the account was created, or null when unknown
     * @param lastVisit    the local day of the previous visit before today, or null when there is none
     * @param yesterday    outcomes of yesterday (may hold no day)
     * @param todayTasks   all of today's tasks, any order (empty when today has no plan)
     * @param noticedTexts active noticed items, newest first
     * @param goalNames    the user's goals
     */
    public static CheckInFacts facts(LocalDate today, LocalDate createdOn, LocalDate lastVisit, DayOutcomesView yesterday,
                                     List<TaskAt> todayTasks, List<String> noticedTexts, List<String> goalNames) {
        CheckInKind kind = kind(today, createdOn, lastVisit);
        List<String> done = List.of();
        List<String> dropped = List.of();
        if (kind == CheckInKind.DAILY) {
            DayOutcomesView.Day day = yesterday.days().stream()
                    .filter(d -> d.date().equals(today.minusDays(1)) && d.status() == DayOutcomesView.Status.PLANNED)
                    .findFirst().orElse(null);
            if (day != null) {
                done = day.done().stream().map(DayOutcomesView.TaskRef::name).toList();
                dropped = day.dropped().stream().map(DayOutcomesView.TaskRef::name).toList();
            }
        }
        List<TaskAt> first = todayTasks.stream().sorted(Comparator.comparing(TaskAt::start)).limit(TODAY_TASKS).toList();
        return new CheckInFacts(kind, done, dropped, first, todayTasks.isEmpty(), nudge(noticedTexts, goalNames));
    }

    static CheckInKind kind(LocalDate today, LocalDate createdOn, LocalDate lastVisit) {
        if (today.equals(createdOn)) {
            return CheckInKind.NEW_USER;
        }
        if (lastVisit != null && ChronoUnit.DAYS.between(lastVisit, today) >= 2) {
            return CheckInKind.RETURNING;
        }
        return CheckInKind.DAILY;
    }

    private static String nudge(List<String> noticedTexts, List<String> goalNames) {
        if (!noticedTexts.isEmpty()) {
            return noticedTexts.get(0);
        }
        return goalNames.isEmpty() ? null : "Toward \"" + goalNames.get(0) + "\"";
    }
}
