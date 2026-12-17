package com.tom.payment.routinemanager.funcs;

/** Text and limit rules for self lessons (specs/F029-self-lessons). Pure: no Spring, no database. */
public final class LessonRules {

    public static final int TEXT_MAX = 1000;

    private LessonRules() {
    }

    /** The trimmed text; throws {@link IllegalArgumentException} (its message is the 400 body) when it is blank or too long. */
    public static String normalize(String text) {
        String trimmed = text == null ? "" : text.strip();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Lesson is required.");
        }
        if (trimmed.length() > TEXT_MAX) {
            throw new IllegalArgumentException("Lesson must be " + TEXT_MAX + " characters or fewer.");
        }
        return trimmed;
    }

    public static String limitReached(int cap) {
        return "You can have up to " + cap + " lessons.";
    }
}
