package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.config.NoticedProperties;
import com.tom.payment.routinemanager.dto.DayOutcomesView.Day;
import com.tom.payment.routinemanager.dto.DayOutcomesView.Status;
import com.tom.payment.routinemanager.dto.DayOutcomesView.TaskRef;
import com.tom.payment.routinemanager.funcs.NoticedPatternRules;
import com.tom.payment.routinemanager.funcs.NoticedPatternRules.Pattern;
import com.tom.payment.routinemanager.model.NoticedKind;

/** Rule: which patterns Buddy finds in 14 finished days and on which days they rest (F021 research R7). */
class NoticedPatternRulesTest {

    private static final NoticedProperties T = new NoticedProperties(null, null, null, null, null, null);
    private static final LocalDate START = LocalDate.of(2026, 11, 4);
    private static final UUID RUN = UUID.randomUUID();
    private static final UUID READ = UUID.randomUUID();

    @Test
    void repeatedDropNeedsThreeOfTheLastSevenDays() {
        List<Day> days = fortnight();
        drop(days, 8, RUN, "Run 6:00");
        drop(days, 9, RUN, "Run 6:00");
        assertTrue(of(days, NoticedKind.REPEATED_DROP).isEmpty());

        drop(days, 13, RUN, "Run 6:00");
        Pattern p = of(days, NoticedKind.REPEATED_DROP).get(0);
        assertEquals(RUN.toString(), p.subjectKey());
        assertEquals(List.of(START.plusDays(8), START.plusDays(9), START.plusDays(13)), p.evidenceDates());
        assertEquals(3, p.minEvidence());
        assertTrue(p.text().contains("3 of the last 7"));
    }

    @Test
    void dropsBeforeTheLastWeekDoNotCountAndARenamedItemIsOneSubject() {
        List<Day> days = fortnight();
        drop(days, 0, RUN, "Run");
        drop(days, 1, RUN, "Run");
        drop(days, 2, RUN, "Run");
        assertTrue(of(days, NoticedKind.REPEATED_DROP).isEmpty());

        drop(days, 7, RUN, "Run");
        drop(days, 10, RUN, "Run 7:00");
        drop(days, 12, RUN, "Run 7:00");
        List<Pattern> found = of(days, NoticedKind.REPEATED_DROP);
        assertEquals(1, found.size());
        assertEquals("Run 7:00", found.get(0).subjectName());
    }

    @Test
    void noPlanDaysNeedTwo() {
        List<Day> days = fortnight();
        days.set(9, new Day(START.plusDays(9), Status.NO_PLAN, List.of(), List.of()));
        assertTrue(of(days, NoticedKind.NO_PLAN_DAYS).isEmpty());

        days.set(11, new Day(START.plusDays(11), Status.NO_PLAN, List.of(), List.of()));
        Pattern p = of(days, NoticedKind.NO_PLAN_DAYS).get(0);
        assertEquals("ALL", p.subjectKey());
        assertEquals(List.of(START.plusDays(9), START.plusDays(11)), p.evidenceDates());
    }

    @Test
    void completionChangeNeedsTwentyPointsAndFiveTasksEachWeek() {
        // Last week 5 of 5 done (100%); this week 3 of 5 (60%): down 40.
        List<Day> days = fortnight();
        for (int i = 0; i < 5; i++) {
            days.set(i, planned(i, List.of("t"), List.of()));
        }
        for (int i = 7; i < 12; i++) {
            days.set(i, i < 10 ? planned(i, List.of("t"), List.of()) : planned(i, List.of(), List.of("t")));
        }
        Pattern down = of(days, NoticedKind.COMPLETION_CHANGE).get(0);
        assertEquals("DOWN", down.subjectKey());
        assertEquals(7, down.evidenceDates().size());
        assertEquals(7, down.minEvidence());

        // 4 of 5 this week = 80%: down exactly 20 -> noticed; 17 of 20 vs 100% is 15 -> not.
        days.set(10, planned(10, List.of("t"), List.of()));
        assertEquals("DOWN", of(days, NoticedKind.COMPLETION_CHANGE).get(0).subjectKey());
        days.set(11, planned(11, List.of("t"), List.of()));
        assertTrue(of(days, NoticedKind.COMPLETION_CHANGE).isEmpty());

        // Up: swap the weeks.
        List<Day> up = fortnight();
        for (int i = 0; i < 5; i++) {
            up.set(i, planned(i, List.of(), List.of("t")));
        }
        for (int i = 7; i < 12; i++) {
            up.set(i, planned(i, List.of("t"), List.of()));
        }
        assertEquals("UP", of(up, NoticedKind.COMPLETION_CHANGE).get(0).subjectKey());

        // A week with fewer than 5 planned tasks gives nothing.
        List<Day> few = fortnight();
        for (int i = 0; i < 4; i++) {
            few.set(i, planned(i, List.of(), List.of("t")));
        }
        for (int i = 7; i < 12; i++) {
            few.set(i, planned(i, List.of("t"), List.of()));
        }
        assertTrue(of(few, NoticedKind.COMPLETION_CHANGE).isEmpty());
    }

    @Test
    void alwaysDoneNeedsFiveDoneDaysAndNoDrop() {
        List<Day> days = fortnight();
        for (int i = 7; i < 11; i++) {
            done(days, i, READ, "Read");
        }
        assertTrue(of(days, NoticedKind.ALWAYS_DONE).isEmpty());

        done(days, 11, READ, "Read");
        Pattern p = of(days, NoticedKind.ALWAYS_DONE).get(0);
        assertEquals(READ.toString(), p.subjectKey());
        assertEquals(5, p.evidenceDates().size());
        assertEquals(5, p.minEvidence());

        drop(days, 12, READ, "Read");
        assertTrue(of(days, NoticedKind.ALWAYS_DONE).isEmpty());
    }

    @Test
    void emptyInputGivesNothing() {
        assertTrue(NoticedPatternRules.detect(List.of(), List.of(), T).isEmpty());
    }

    @Test
    void undoingBuddyThreeTimesIsNoticedCountingEventsNotDays() {
        List<LocalDate> twice = List.of(START, START);
        assertTrue(NoticedPatternRules.detect(fortnight(), twice, T).stream().noneMatch(p -> p.kind() == NoticedKind.BUDDY_UNDONE));

        List<LocalDate> thrice = List.of(START, START, START.plusDays(2));
        Pattern p = NoticedPatternRules.detect(fortnight(), thrice, T).stream()
                .filter(x -> x.kind() == NoticedKind.BUDDY_UNDONE).findFirst().orElseThrow();
        assertEquals("ALL", p.subjectKey());
        assertEquals(thrice, p.evidenceDates());
        assertEquals(3, p.minEvidence());
        assertEquals("I'll ask before changing your plan.", p.text());
    }

    // ---------- helpers ----------

    private static List<Pattern> of(List<Day> days, NoticedKind kind) {
        return NoticedPatternRules.detect(days, List.of(), T).stream().filter(p -> p.kind() == kind).toList();
    }

    /** 14 days with an empty plan each ("planned" with no tasks counts as a plan day only through its tasks). */
    private static List<Day> fortnight() {
        List<Day> days = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            days.add(new Day(START.plusDays(i), Status.PLANNED, List.of(), List.of()));
        }
        return days;
    }

    private static Day planned(int index, List<String> done, List<String> dropped) {
        return new Day(START.plusDays(index), Status.PLANNED,
                done.stream().map(n -> new TaskRef(n, null)).toList(),
                dropped.stream().map(n -> new TaskRef(n, null)).toList());
    }

    private static void drop(List<Day> days, int index, UUID item, String name) {
        Day d = days.get(index);
        List<TaskRef> dropped = new ArrayList<>(d.dropped());
        dropped.add(new TaskRef(name, item));
        days.set(index, new Day(d.date(), d.status(), d.done(), dropped));
    }

    private static void done(List<Day> days, int index, UUID item, String name) {
        Day d = days.get(index);
        List<TaskRef> done = new ArrayList<>(d.done());
        done.add(new TaskRef(name, item));
        days.set(index, new Day(d.date(), d.status(), done, d.dropped()));
    }
}
