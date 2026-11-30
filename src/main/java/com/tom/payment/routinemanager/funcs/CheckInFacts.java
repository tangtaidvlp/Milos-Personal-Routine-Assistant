package com.tom.payment.routinemanager.funcs;

import java.time.LocalTime;
import java.util.List;

/**
 * What one check-in is about (F023 data-model §4). Yesterday's lists are empty unless the kind is {@code DAILY}.
 *
 * @param todayFirst today's first tasks by start time, at most 3
 * @param noPlan     today has no tasks
 * @param nudge      the one thing to nudge toward (a noticed item, else {@code Toward "<goal>"}), or null
 */
public record CheckInFacts(CheckInKind kind, List<String> yesterdayDone, List<String> yesterdayDropped,
                           List<TaskAt> todayFirst, boolean noPlan, String nudge) {

    public record TaskAt(String name, LocalTime start) {
    }

    public CheckInFacts {
        yesterdayDone = List.copyOf(yesterdayDone);
        yesterdayDropped = List.copyOf(yesterdayDropped);
        todayFirst = List.copyOf(todayFirst);
    }
}
