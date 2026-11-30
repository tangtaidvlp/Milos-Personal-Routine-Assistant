package com.tom.payment.routinemanager.funcs;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import com.tom.payment.routinemanager.funcs.CheckInFacts.TaskAt;

/**
 * The fixed check-in used when Buddy's text is refused (and by the mock AI) (F023, research R5).
 * At most 5 sentences, no blame words, every dropped task named. Pure.
 */
public final class CheckInTemplate {

    private static final String NO_PLAN = "Today has no plan yet, so shall I copy your routine into it, or would you like us to plan it together?";
    private static final String GENERIC_NUDGE = "One small step at a time is plenty today.";

    private CheckInTemplate() {
    }

    public static String text(CheckInFacts facts) {
        List<String> sentences = new ArrayList<>();
        switch (facts.kind()) {
            case DAILY -> {
                sentences.add("Good morning!");
                if (!facts.yesterdayDone().isEmpty()) {
                    sentences.add("Nice work yesterday on " + names(facts.yesterdayDone()) + ".");
                }
                if (!facts.yesterdayDropped().isEmpty()) {
                    sentences.add(names(facts.yesterdayDropped()) + " didn't fit yesterday, and that is okay.");
                }
            }
            case RETURNING -> sentences.add("Welcome back, it is good to see you!");
            case NEW_USER -> sentences.add("Welcome to Routine Buddy, I'm glad you're here!");
        }
        sentences.add(facts.noPlan() ? NO_PLAN : "Today starts with " + tasks(facts.todayFirst()) + ".");
        sentences.add(nudge(facts.nudge()));
        return String.join(" ", sentences);
    }

    private static String nudge(String nudge) {
        if (nudge == null || nudge.isBlank()) {
            return GENERIC_NUDGE;
        }
        if (nudge.startsWith("Toward ")) {
            return "Today is a good day to move toward " + nudge.substring("Toward ".length()) + ".";
        }
        String first = CheckInTextCheck.firstSentence(nudge);
        return first.matches(".*[.!?][\"')]*$") ? first : first + ".";
    }

    private static String tasks(List<TaskAt> tasks) {
        return join(tasks.stream().map(t -> "\"" + t.name() + "\" at " + t.start()).toList());
    }

    private static String names(List<String> names) {
        return join(names.stream().map(n -> "\"" + n + "\"").toList());
    }

    /** {@code a}, {@code a and b}, {@code a, b and c}. */
    private static String join(List<String> items) {
        if (items.size() == 1) {
            return items.get(0);
        }
        return items.subList(0, items.size() - 1).stream().collect(Collectors.joining(", ")) + " and " + items.get(items.size() - 1);
    }
}
