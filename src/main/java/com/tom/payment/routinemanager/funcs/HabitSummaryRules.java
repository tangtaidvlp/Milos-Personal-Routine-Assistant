package com.tom.payment.routinemanager.funcs;

import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.tom.payment.routinemanager.model.AppEvent;
import com.tom.payment.routinemanager.model.AppEventKind;

/** How the user used the app in the last 7 days, for Buddy's context (specs/F025-usage-analytics, data-model). */
public final class HabitSummaryRules {

    /** Under half of the 7 days. */
    static final int LOW_USE_BELOW_DAYS = 4;

    /** @param usualOpenTime morning / afternoon / evening / night, null when the app was not opened */
    public record Habits(String usualOpenTime, int daysUsed, int reflectionDays, int buddyMessages, int buddyUndone,
            boolean lowUse) {
    }

    private HabitSummaryRules() {
    }

    public static Habits summarize(List<AppEvent> lastSevenDays) {
        List<AppEvent> opened = of(lastSevenDays, AppEventKind.APP_OPENED);
        int daysUsed = distinctDays(opened);
        Map<String, Long> buckets = opened.stream()
                .collect(Collectors.groupingBy(e -> bucket(e.getLocalTime()), Collectors.counting()));
        // Ties go to the earlier part of the day.
        String usual = buckets.entrySet().stream()
                .max(Comparator.<Map.Entry<String, Long>>comparingLong(Map.Entry::getValue)
                        .thenComparing(e -> -ORDER.indexOf(e.getKey())))
                .map(Map.Entry::getKey).orElse(null);
        return new Habits(usual, daysUsed, distinctDays(of(lastSevenDays, AppEventKind.REFLECTION_WRITTEN)),
                of(lastSevenDays, AppEventKind.BUDDY_MESSAGE).size(), of(lastSevenDays, AppEventKind.BUDDY_UNDONE).size(),
                daysUsed < LOW_USE_BELOW_DAYS);
    }

    private static final List<String> ORDER = List.of("morning", "afternoon", "evening", "night");

    private static String bucket(LocalTime time) {
        int hour = time.getHour();
        if (hour >= 5 && hour < 12) {
            return "morning";
        }
        if (hour >= 12 && hour < 17) {
            return "afternoon";
        }
        return hour >= 17 && hour < 22 ? "evening" : "night";
    }

    private static List<AppEvent> of(List<AppEvent> events, AppEventKind kind) {
        return events.stream().filter(e -> e.getKind() == kind).toList();
    }

    private static int distinctDays(List<AppEvent> events) {
        return (int) events.stream().map(AppEvent::getLocalDate).distinct().count();
    }
}
