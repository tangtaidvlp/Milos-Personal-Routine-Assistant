package com.tom.payment.routinemanager.funcs;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import com.tom.payment.routinemanager.dto.AnalyticsView;
import com.tom.payment.routinemanager.dto.AnalyticsView.Weekday;
import com.tom.payment.routinemanager.dto.DayOutcomesView;
import com.tom.payment.routinemanager.dto.DayOutcomesView.RoutineItem;
import com.tom.payment.routinemanager.dto.DayOutcomesView.Status;

/** Figures of the analytics page from day outcomes (specs/F025-usage-analytics/contracts/analytics-api.md). */
public final class AnalyticsRules {

    private static final int LIST_MAX = 3;
    private static final int MOST_DROPPED_MIN = 2;
    private static final int ALWAYS_DONE_MIN = 3;
    private static final int WEEKDAY_MIN_DAYS = 2;

    private AnalyticsRules() {
    }

    /** @param previous the same-length range just before {@code current} */
    public static AnalyticsView compute(DayOutcomesView current, DayOutcomesView previous, int appUseDays) {
        List<AnalyticsView.Day> days = current.days().stream()
                .map(d -> new AnalyticsView.Day(d.date(), d.status(), d.done().size(), d.dropped().size())).toList();
        int done = days.stream().mapToInt(AnalyticsView.Day::done).sum();
        int dropped = days.stream().mapToInt(AnalyticsView.Day::dropped).sum();
        int noPlanDays = (int) days.stream().filter(d -> d.status() == Status.NO_PLAN).count();

        List<AnalyticsView.Dropped> mostDropped = current.routineItems().stream()
                .filter(i -> i.dropped() >= MOST_DROPPED_MIN)
                .sorted(Comparator.comparingInt(RoutineItem::dropped).reversed().thenComparing(RoutineItem::name))
                .limit(LIST_MAX).map(i -> new AnalyticsView.Dropped(i.name(), i.dropped(), i.planned())).toList();
        List<AnalyticsView.Done> alwaysDone = current.routineItems().stream()
                .filter(i -> i.planned() >= ALWAYS_DONE_MIN && i.dropped() == 0)
                .sorted(Comparator.comparingInt(RoutineItem::planned).reversed().thenComparing(RoutineItem::name))
                .limit(LIST_MAX).map(i -> new AnalyticsView.Done(i.name(), i.planned())).toList();

        Weekday[] weekdays = bestAndHardest(days);
        return new AnalyticsView(current.from(), current.to(), days.size(), rate(done, dropped),
                rate(previous.days().stream().mapToInt(d -> d.done().size()).sum(),
                        previous.days().stream().mapToInt(d -> d.dropped().size()).sum()),
                done, dropped, noPlanDays, appUseDays, days, mostDropped, alwaysDone, weekdays[0], weekdays[1]);
    }

    /** Done share of done + dropped, rounded; null when nothing was planned. */
    static Integer rate(int done, int dropped) {
        return done + dropped == 0 ? null : (int) Math.round(100.0 * done / (done + dropped));
    }

    /** {best, hardest}; both null unless every weekday has enough planned days. Ties go to the earlier weekday. */
    private static Weekday[] bestAndHardest(List<AnalyticsView.Day> days) {
        Map<DayOfWeek, int[]> byDay = new EnumMap<>(DayOfWeek.class);   // planned days, done, dropped
        days.stream().filter(d -> d.status() == Status.PLANNED).forEach(d -> {
            int[] c = byDay.computeIfAbsent(d.date().getDayOfWeek(), k -> new int[3]);
            c[0]++;
            c[1] += d.done();
            c[2] += d.dropped();
        });
        List<Weekday> rates = new ArrayList<>();
        for (DayOfWeek day : DayOfWeek.values()) {
            int[] c = byDay.get(day);
            if (c == null || c[0] < WEEKDAY_MIN_DAYS) {
                return new Weekday[] {null, null};
            }
            rates.add(new Weekday(day, rate(c[1], c[2])));
        }
        Weekday best = rates.get(0);
        Weekday hardest = rates.get(0);
        for (Weekday w : rates) {
            best = w.completionRate() > best.completionRate() ? w : best;
            hardest = w.completionRate() < hardest.completionRate() ? w : hardest;
        }
        return new Weekday[] {best, hardest};
    }
}
