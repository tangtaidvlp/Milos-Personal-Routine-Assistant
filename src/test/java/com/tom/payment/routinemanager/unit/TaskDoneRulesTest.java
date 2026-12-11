package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalTime;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.funcs.TaskDoneRules;

/** What a task's nullable {@code completed} means (F025). */
class TaskDoneRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);
    private static final LocalTime NOW = LocalTime.of(12, 0);
    private static final LocalTime PASSED = LocalTime.of(10, 0);
    private static final LocalTime FUTURE = LocalTime.of(14, 0);

    @Test
    void anUntouchedTaskCountsAsDoneInAFinishedDay() {
        assertTrue(TaskDoneRules.outcomeDone(null));
        assertTrue(TaskDoneRules.outcomeDone(true));
        assertFalse(TaskDoneRules.outcomeDone(false));
    }

    @Test
    void aStoredValueIsShownAsIs() {
        for (LocalDate date : new LocalDate[] {TODAY.minusDays(1), TODAY, TODAY.plusDays(1)}) {
            assertTrue(TaskDoneRules.shownDone(true, date, FUTURE, 30, TODAY, NOW));
            assertFalse(TaskDoneRules.shownDone(false, date, PASSED, 30, TODAY, NOW));
        }
    }

    @Test
    void anUntouchedTaskLooksDoneOnceItsTimeHasPassed() {
        assertTrue(TaskDoneRules.shownDone(null, TODAY.minusDays(1), FUTURE, 30, TODAY, NOW));
        assertTrue(TaskDoneRules.shownDone(null, TODAY, PASSED, 30, TODAY, NOW));
        assertTrue(TaskDoneRules.shownDone(null, TODAY, NOW, 0, TODAY, NOW));
        assertFalse(TaskDoneRules.shownDone(null, TODAY, FUTURE, 30, TODAY, NOW));
        assertFalse(TaskDoneRules.shownDone(null, TODAY.plusDays(1), PASSED, 30, TODAY, NOW));
    }

    @Test
    void anOvernightTaskIsNotPassedOnItsOwnDay() {
        LocalTime start = LocalTime.of(23, 0);
        assertFalse(TaskDoneRules.shownDone(null, TODAY, start, 120, TODAY, LocalTime.of(1, 0)));
        assertTrue(TaskDoneRules.shownDone(null, TODAY.minusDays(1), start, 120, TODAY, LocalTime.of(1, 0)));
    }
}
