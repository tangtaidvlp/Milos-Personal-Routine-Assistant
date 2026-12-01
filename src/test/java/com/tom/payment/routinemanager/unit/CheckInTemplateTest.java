package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalTime;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.funcs.CheckInFacts;
import com.tom.payment.routinemanager.funcs.CheckInFacts.TaskAt;
import com.tom.payment.routinemanager.funcs.CheckInKind;
import com.tom.payment.routinemanager.funcs.CheckInTemplate;
import com.tom.payment.routinemanager.funcs.CheckInTextCheck;

/** Rule: the fixed check-in always meets the text rules (F023, research R5). */
class CheckInTemplateTest {

    private static final List<TaskAt> TODAY = List.of(new TaskAt("Run", LocalTime.of(6, 0)), new TaskAt("Read", LocalTime.of(21, 0)));

    @Test
    void everyKindWithOrWithoutAPlanPassesTheCheck() {
        for (CheckInKind kind : CheckInKind.values()) {
            for (boolean noPlan : new boolean[] {false, true}) {
                for (String nudge : new String[] {null, "Toward \"Run a 10k\"", "Gym was dropped 3 days. Try a shorter slot."}) {
                    CheckInFacts facts = new CheckInFacts(kind, List.of("Read"), List.of("Run", "Gym"),
                            noPlan ? List.of() : TODAY, noPlan, nudge);
                    String text = CheckInTemplate.text(facts);
                    assertTrue(CheckInTextCheck.accepts(text, facts), text);
                }
            }
        }
    }

    @Test
    void aDailyCheckInNamesEveryDroppedAndDoneTask() {
        String text = CheckInTemplate.text(new CheckInFacts(CheckInKind.DAILY, List.of("Read", "Walk"), List.of("Run", "Gym"),
                TODAY, false, null));
        Stream.of("\"Read\"", "\"Walk\"", "\"Run\"", "\"Gym\"").forEach(n -> assertTrue(text.contains(n), n + " in " + text));
        assertTrue(text.contains("\"Run\" at 06:00"), text);
    }

    @Test
    void withoutAPlanItOffersToCopyTheRoutineOrPlanTogether() {
        String text = CheckInTemplate.text(new CheckInFacts(CheckInKind.DAILY, List.of(), List.of(), List.of(), true, null));
        assertTrue(text.contains("copy your routine"), text);
        assertTrue(text.contains("plan it together"), text);
    }

    @Test
    void returningIsOneWelcomeBackLineWithoutNames() {
        String text = CheckInTemplate.text(new CheckInFacts(CheckInKind.RETURNING, List.of("Read"), List.of("Run"), TODAY, false, null));
        assertTrue(text.startsWith("Welcome back"), text);
        assertEquals(1, text.split("Welcome back", -1).length - 1);
        assertFalse(text.contains("yesterday"), text);
    }

    @Test
    void aNewUserGetsAWelcomeAndNoRecap() {
        String text = CheckInTemplate.text(new CheckInFacts(CheckInKind.NEW_USER, List.of("Read"), List.of("Run"), TODAY, false, null));
        assertTrue(text.startsWith("Welcome"), text);
        assertFalse(text.contains("yesterday"), text);
    }

    @Test
    void thereIsExactlyOneNudgeSentence() {
        String generic = CheckInTemplate.text(new CheckInFacts(CheckInKind.NEW_USER, List.of(), List.of(), TODAY, false, null));
        assertTrue(generic.endsWith("One small step at a time is plenty today."), generic);
        String goal = CheckInTemplate.text(new CheckInFacts(CheckInKind.NEW_USER, List.of(), List.of(), TODAY, false, "Toward \"Run a 10k\""));
        assertTrue(goal.endsWith("move toward \"Run a 10k\"."), goal);
        String noticed = CheckInTemplate.text(new CheckInFacts(CheckInKind.NEW_USER, List.of(), List.of(), TODAY, false,
                "Gym was dropped 3 days. Try a shorter slot."));
        assertTrue(noticed.endsWith("Gym was dropped 3 days."), noticed);
        assertFalse(noticed.contains("shorter"), noticed);
    }

    @Test
    void eightDroppedTasksStayWithinFiveSentences() {
        List<String> dropped = List.of("A", "B", "C", "D", "E", "F", "G", "H");
        CheckInFacts facts = new CheckInFacts(CheckInKind.DAILY, List.of("Z"), dropped, TODAY, false, "Toward \"G\"");
        assertTrue(CheckInTextCheck.sentences(CheckInTemplate.text(facts)) <= 5);
        assertTrue(CheckInTextCheck.accepts(CheckInTemplate.text(facts), facts));
    }
}
