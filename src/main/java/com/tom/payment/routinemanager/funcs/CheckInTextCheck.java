package com.tom.payment.routinemanager.funcs;

import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Whether Buddy's check-in text may be posted as is (F023, research R5): not blank, at most 5
 * sentences, no blame words and, for a daily check-in, every dropped task named. Pure.
 */
public final class CheckInTextCheck {

    static final int MAX_SENTENCES = 5;

    /** A sentence ends at . ! ? (closing quotes allowed) followed by space, or at a line break. */
    private static final Pattern SENTENCE_BREAK = Pattern.compile("(?<=[.!?][\"')]{0,2})\\s+|\\R+");

    private CheckInTextCheck() {
    }

    public static boolean accepts(String text, CheckInFacts facts) {
        if (text == null || text.isBlank()) {
            return false;
        }
        if (sentences(text) > MAX_SENTENCES) {
            return false;
        }
        if (BuddyBaseRules.BLAME_WORDS.stream().anyMatch(word -> containsWord(text, word))) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        return facts.kind() != CheckInKind.DAILY
                || facts.yesterdayDropped().stream().allMatch(name -> lower.contains(name.toLowerCase(Locale.ROOT)));
    }

    /** Number of sentences, counting each line (also a list item) as at least one. */
    public static int sentences(String text) {
        return (int) Arrays.stream(SENTENCE_BREAK.split(text.trim())).filter(s -> !s.isBlank()).count();
    }

    /** The first sentence of the text. */
    public static String firstSentence(String text) {
        return SENTENCE_BREAK.split(text.trim(), 2)[0];
    }

    private static boolean containsWord(String text, String word) {
        return Pattern.compile("\\b" + Pattern.quote(word) + "\\b", Pattern.CASE_INSENSITIVE).matcher(text).find();
    }
}
