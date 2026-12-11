package com.tom.payment.routinemanager.funcs;

import java.time.LocalDate;
import java.time.LocalTime;

/** What a task's {@code completed} (null = untouched, true = done, false = marked not done) means (F025). */
public final class TaskDoneRules {

    private TaskDoneRules() {
    }

    /** Finished-day outcome: an untouched task counts as done. */
    public static boolean outcomeDone(Boolean completed) {
        return !Boolean.FALSE.equals(completed);
    }

    /** Done as the user sees it: an untouched task looks done once its day, or its end time today, has passed. */
    public static boolean shownDone(Boolean completed, LocalDate date, LocalTime start, int durationMinutes,
            LocalDate today, LocalTime now) {
        if (completed != null) {
            return completed;
        }
        // Minutes, not LocalTime.plus: an overnight task is not passed on its own day.
        return date.isBefore(today) || (date.equals(today) && start != null
                && start.toSecondOfDay() / 60 + durationMinutes <= now.toSecondOfDay() / 60);
    }
}
