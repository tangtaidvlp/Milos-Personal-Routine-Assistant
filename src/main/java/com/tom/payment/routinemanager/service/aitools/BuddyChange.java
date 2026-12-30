package com.tom.payment.routinemanager.service.aitools;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.Collectors;

import com.tom.payment.routinemanager.model.DefaultRoutine.RoutineTypeEnum;

/**
 * One change Buddy made during a message (F022). {@code summary} is a plain sentence with task
 * names, used for the fallback reply; the scope and date or routine type tell the page what to reload ({@code TODO} has neither).
 */
public record BuddyChange(Scope scope, LocalDate date, RoutineTypeEnum routineType, String summary) {

    public enum Scope { DAY, ROUTINE, REFLECTION, TODO }

    /** Task names for a summary: {@code "Gym", "Run"}. */
    static String quoted(List<String> names) {
        return names.stream().map(n -> "\"" + n + "\"").collect(Collectors.joining(", "));
    }

    /** One new task for a summary: {@code "Gym" (07:00)}. */
    static String quotedAt(String name, LocalTime start) {
        return "\"" + name + "\" (" + start + ")";
    }

    public static BuddyChange day(LocalDate date, String summary) {
        return new BuddyChange(Scope.DAY, date, null, summary);
    }

    public static BuddyChange routine(RoutineTypeEnum type, String summary) {
        return new BuddyChange(Scope.ROUTINE, null, type, summary);
    }

    public static BuddyChange todo(String summary) {
        return new BuddyChange(Scope.TODO, null, null, summary);
    }

    public static BuddyChange reflection(LocalDate date, String summary) {
        return new BuddyChange(Scope.REFLECTION, date, null, summary);
    }
}
