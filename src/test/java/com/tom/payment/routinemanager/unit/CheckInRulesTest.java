package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.dto.DayOutcomesView;
import com.tom.payment.routinemanager.dto.DayOutcomesView.Status;
import com.tom.payment.routinemanager.dto.DayOutcomesView.TaskRef;
import com.tom.payment.routinemanager.funcs.CheckInFacts;
import com.tom.payment.routinemanager.funcs.CheckInFacts.TaskAt;
import com.tom.payment.routinemanager.funcs.CheckInKind;
import com.tom.payment.routinemanager.funcs.CheckInRules;

/** Rule: what kind of check-in a user gets and what it is about (F023). */
class CheckInRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);
    private static final DayOutcomesView YESTERDAY = outcomes(Status.PLANNED, List.of("Read"), List.of("Run", "Gym"));

    @Test
    void kindFollowsTheCreationDayAndTheLastVisit() {
        assertEquals(CheckInKind.DAILY, kind(null, null));
        assertEquals(CheckInKind.DAILY, kind(null, TODAY.minusDays(1)));
        assertEquals(CheckInKind.RETURNING, kind(null, TODAY.minusDays(2)));
        assertEquals(CheckInKind.RETURNING, kind(null, TODAY.minusDays(30)));
        assertEquals(CheckInKind.NEW_USER, kind(TODAY, null));
        assertEquals(CheckInKind.NEW_USER, kind(TODAY, TODAY.minusDays(4)), "a new account wins over a break");
        assertEquals(CheckInKind.DAILY, kind(TODAY.minusDays(1), TODAY.minusDays(1)));
    }

    @Test
    void yesterdaysNamesOnlyForADailyCheckIn() {
        CheckInFacts daily = facts(null, TODAY.minusDays(1), YESTERDAY, List.of(), List.of(), List.of());
        assertEquals(List.of("Read"), daily.yesterdayDone());
        assertEquals(List.of("Run", "Gym"), daily.yesterdayDropped());

        CheckInFacts returning = facts(null, TODAY.minusDays(3), YESTERDAY, List.of(), List.of(), List.of());
        assertTrue(returning.yesterdayDone().isEmpty());
        assertTrue(returning.yesterdayDropped().isEmpty());
        assertTrue(facts(TODAY, null, YESTERDAY, List.of(), List.of(), List.of()).yesterdayDropped().isEmpty());
    }

    @Test
    void aDayWithoutAPlanHasNoNames() {
        CheckInFacts facts = facts(null, TODAY.minusDays(1), outcomes(Status.NO_PLAN, List.of(), List.of()), List.of(), List.of(), List.of());
        assertTrue(facts.yesterdayDone().isEmpty());
        assertTrue(facts.yesterdayDropped().isEmpty());
        assertTrue(facts(null, TODAY.minusDays(1), new DayOutcomesView(TODAY, TODAY, List.of(), List.of()),
                List.of(), List.of(), List.of()).yesterdayDropped().isEmpty());
    }

    @Test
    void todayShowsTheFirstThreeTasksByStartTime() {
        List<TaskAt> tasks = List.of(at("D", 18), at("B", 8), at("A", 6), at("C", 12));
        CheckInFacts facts = facts(null, null, YESTERDAY, tasks, List.of(), List.of());
        assertEquals(List.of("A", "B", "C"), facts.todayFirst().stream().map(TaskAt::name).toList());
        assertFalse(facts.noPlan());
        assertTrue(facts(null, null, YESTERDAY, List.of(), List.of(), List.of()).noPlan());
    }

    @Test
    void theNudgeIsTheFirstNoticedItemElseTheFirstGoal() {
        assertEquals("Run was dropped 3 days", facts(null, null, YESTERDAY, List.of(), List.of("Run was dropped 3 days", "x"), List.of("G")).nudge());
        assertEquals("Toward \"Run a 10k\"", facts(null, null, YESTERDAY, List.of(), List.of(), List.of("Run a 10k", "G2")).nudge());
        assertNull(facts(null, null, YESTERDAY, List.of(), List.of(), List.of()).nudge());
    }

    private static CheckInKind kind(LocalDate createdOn, LocalDate lastVisit) {
        return facts(createdOn, lastVisit, YESTERDAY, List.of(), List.of(), List.of()).kind();
    }

    private static CheckInFacts facts(LocalDate createdOn, LocalDate lastVisit, DayOutcomesView yesterday,
                                      List<TaskAt> tasks, List<String> noticed, List<String> goals) {
        return CheckInRules.facts(TODAY, createdOn, lastVisit, yesterday, tasks, noticed, goals);
    }

    private static TaskAt at(String name, int hour) {
        return new TaskAt(name, LocalTime.of(hour, 0));
    }

    private static DayOutcomesView outcomes(Status status, List<String> done, List<String> dropped) {
        LocalDate day = TODAY.minusDays(1);
        return new DayOutcomesView(day, day, List.of(new DayOutcomesView.Day(day, status,
                done.stream().map(n -> new TaskRef(n, null)).toList(),
                dropped.stream().map(n -> new TaskRef(n, null)).toList())), List.of());
    }
}
