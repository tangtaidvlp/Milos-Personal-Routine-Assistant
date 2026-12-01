package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.tom.payment.routinemanager.funcs.BuddyBaseRules;
import com.tom.payment.routinemanager.funcs.CheckInFacts;
import com.tom.payment.routinemanager.funcs.CheckInKind;
import com.tom.payment.routinemanager.funcs.CheckInTextCheck;

/** Rule: which check-in text from the AI may be posted (F023, research R5). */
class CheckInTextCheckTest {

    private static final CheckInFacts DAILY = facts(CheckInKind.DAILY, List.of("Run", "Gym"));

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\n"})
    void aBlankTextIsRefused(String text) {
        assertFalse(CheckInTextCheck.accepts(text, facts(CheckInKind.NEW_USER, List.of())));
        assertFalse(CheckInTextCheck.accepts(null, facts(CheckInKind.NEW_USER, List.of())));
    }

    @Test
    void fiveSentencesAreFineAndSixAreNot() {
        CheckInFacts facts = facts(CheckInKind.NEW_USER, List.of());
        assertTrue(CheckInTextCheck.accepts("One. Two! Three? Four. Five.", facts));
        assertFalse(CheckInTextCheck.accepts("One. Two! Three? Four. Five. Six.", facts));
        assertFalse(CheckInTextCheck.accepts("One.\nTwo.\nThree.\nFour.\nFive.\nSix.", facts));
        assertFalse(CheckInTextCheck.accepts("Hi\n- a\n- b\n- c\n- d\n- e", facts), "list items count as sentences");
        assertEquals(2, CheckInTextCheck.sentences("Nice work on \"Read.\" Then Gym."));
    }

    @Test
    void blameWordsAreRefusedAsWholeWordsInAnyCase() {
        CheckInFacts facts = facts(CheckInKind.NEW_USER, List.of());
        for (String word : BuddyBaseRules.BLAME_WORDS) {
            assertFalse(CheckInTextCheck.accepts("You " + word + " it.", facts), word);
            assertFalse(CheckInTextCheck.accepts("You " + word.toUpperCase() + " it.", facts), word);
        }
        assertTrue(CheckInTextCheck.accepts("A lonely, unfailed, onlyness morning.", facts), "not inside other words");
    }

    @Test
    void aDailyCheckInNamesEveryDroppedTask() {
        assertTrue(CheckInTextCheck.accepts("Run and GYM did not fit yesterday, and that is okay.", DAILY));
        assertFalse(CheckInTextCheck.accepts("Run did not fit yesterday.", DAILY));
    }

    @Test
    void otherKindsNeedNoNames() {
        assertTrue(CheckInTextCheck.accepts("Welcome back!", facts(CheckInKind.RETURNING, List.of("Run"))));
        assertTrue(CheckInTextCheck.accepts("Welcome!", facts(CheckInKind.NEW_USER, List.of())));
    }

    private static CheckInFacts facts(CheckInKind kind, List<String> dropped) {
        return new CheckInFacts(kind, List.of(), dropped, List.of(), false, null);
    }
}
