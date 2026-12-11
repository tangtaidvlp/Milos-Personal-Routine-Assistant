package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.funcs.HabitSummaryRules;
import com.tom.payment.routinemanager.funcs.HabitSummaryRules.Habits;
import com.tom.payment.routinemanager.model.AppEvent;
import com.tom.payment.routinemanager.model.AppEventKind;

/** How the user used the app in the last 7 days (F025). */
class HabitSummaryRulesTest {

    private static final LocalDate D1 = LocalDate.of(2026, 11, 11);

    @Test
    void noEventsIsLowUseWithNoUsualTime() {
        Habits habits = HabitSummaryRules.summarize(List.of());

        assertNull(habits.usualOpenTime());
        assertEquals(0, habits.daysUsed());
        assertTrue(habits.lowUse());
    }

    @Test
    void countsDaysMessagesUndosAndTheMostFrequentPartOfTheDay() {
        List<AppEvent> events = new ArrayList<>();
        events.add(event(AppEventKind.APP_OPENED, 0, 19, 0));
        events.add(event(AppEventKind.APP_OPENED, 0, 21, 59));    // same day
        events.add(event(AppEventKind.APP_OPENED, 1, 20, 0));
        events.add(event(AppEventKind.APP_OPENED, 2, 7, 0));
        events.add(event(AppEventKind.APP_OPENED, 3, 13, 0));
        events.add(event(AppEventKind.REFLECTION_WRITTEN, 1, 21, 0));
        events.add(event(AppEventKind.REFLECTION_WRITTEN, 1, 22, 0));
        events.add(event(AppEventKind.BUDDY_MESSAGE, 1, 9, 0));
        events.add(event(AppEventKind.BUDDY_MESSAGE, 2, 9, 0));
        events.add(event(AppEventKind.BUDDY_UNDONE, 2, 9, 0));
        events.add(event(AppEventKind.GOAL_EDITED, 2, 9, 0));

        Habits habits = HabitSummaryRules.summarize(events);

        assertEquals("evening", habits.usualOpenTime());
        assertEquals(4, habits.daysUsed());
        assertFalse(habits.lowUse());
        assertEquals(1, habits.reflectionDays());
        assertEquals(2, habits.buddyMessages());
        assertEquals(1, habits.buddyUndone());
    }

    @Test
    void partsOfTheDayHaveTheirBoundaries() {
        assertEquals("night", usual(5, 59));
        assertEquals("morning", usual(6, 0));
        assertEquals("afternoon", usual(12, 0));
        assertEquals("afternoon", usual(17, 59));
        assertEquals("evening", usual(18, 0));
        assertEquals("night", usual(22, 0));
        assertEquals("night", usual(0, 30));
    }

    @Test
    void threeDaysOfUseIsLowAndFourIsNot() {
        assertTrue(HabitSummaryRules.summarize(opened(3)).lowUse());
        assertFalse(HabitSummaryRules.summarize(opened(4)).lowUse());
    }

    private static String usual(int hour, int minute) {
        return HabitSummaryRules.summarize(List.of(event(AppEventKind.APP_OPENED, 0, hour, minute))).usualOpenTime();
    }

    private static List<AppEvent> opened(int days) {
        List<AppEvent> events = new ArrayList<>();
        for (int i = 0; i < days; i++) {
            events.add(event(AppEventKind.APP_OPENED, i, 9, 0));
        }
        return events;
    }

    private static AppEvent event(AppEventKind kind, int dayOffset, int hour, int minute) {
        AppEvent e = new AppEvent();
        e.setKind(kind);
        e.setLocalDate(D1.plusDays(dayOffset));
        e.setLocalTime(LocalTime.of(hour, minute));
        return e;
    }
}
