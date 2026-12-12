package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.dto.AnalyticsView;
import com.tom.payment.routinemanager.dto.AnalyticsView.Done;
import com.tom.payment.routinemanager.dto.AnalyticsView.Dropped;
import com.tom.payment.routinemanager.dto.AnalyticsView.Weekday;
import com.tom.payment.routinemanager.dto.DayOutcomesView;
import com.tom.payment.routinemanager.dto.DayOutcomesView.Status;
import com.tom.payment.routinemanager.model.TaskCategory;
import com.tom.payment.routinemanager.funcs.AnalyticsRules;
import com.tom.payment.routinemanager.funcs.DayOutcomeRules;
import com.tom.payment.routinemanager.funcs.DayTaskRow;

/** Figures of the analytics page (F025). */
class AnalyticsRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);   // a Wednesday
    private static final LocalDate WEEK_AGO = TODAY.minusDays(7);
    private static final UUID RUN = UUID.randomUUID();
    private static final UUID READ = UUID.randomUUID();

    @Test
    void sevenDaysGiveTheFiguresOfTheContract() {
        int[][] counts = {{4, 1}, {3, 1}, null, {3, 1}, {4, 1}, {3, 1}, {3, 0}};   // done, dropped; null = no plan
        List<DayTaskRow> rows = new ArrayList<>();
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] != null) {
                rows.addAll(day(WEEK_AGO.plusDays(i), counts[i][0], counts[i][1]));
            }
        }
        DayOutcomesView previous = DayOutcomeRules.compute(WEEK_AGO.minusDays(7), WEEK_AGO.minusDays(1), null, TODAY,
                day(WEEK_AGO.minusDays(3), 37, 13));

        AnalyticsView view = AnalyticsRules.compute(DayOutcomeRules.compute(WEEK_AGO, TODAY, null, TODAY, rows), previous, 6, rows, Map.of());

        assertEquals(WEEK_AGO, view.from());
        assertEquals(TODAY.minusDays(1), view.to());
        assertEquals(7, view.finishedDays());
        assertEquals(20, view.done());
        assertEquals(5, view.dropped());
        assertEquals(80, view.completionRate());
        assertEquals(74, view.previousCompletionRate());
        assertEquals(1, view.noPlanDays());
        assertEquals(6, view.appUseDays());
        assertEquals(7, view.days().size());
        assertEquals(new AnalyticsView.Day(WEEK_AGO, Status.PLANNED, 4, 1, List.of(new AnalyticsView.CategoryMinutes(null, 120))), view.days().get(0));
        assertEquals(Status.NO_PLAN, view.days().get(2).status());
        assertEquals(List.of(new Dropped("Run", 5, 5)), view.mostDropped());
        assertEquals(List.of(new Done("Read", 6)), view.alwaysDone());
        assertNull(view.bestWeekday());
        assertNull(view.hardestWeekday());
    }

    @Test
    void weekdaysAppearWhenEachHasTwoPlannedDaysAndTiesGoToTheEarlierDay() {
        LocalDate monday = LocalDate.of(2026, 11, 2);
        List<DayTaskRow> rows = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            LocalDate date = monday.plusDays(i);
            rows.addAll(switch (date.getDayOfWeek()) {
                case MONDAY, TUESDAY -> day(date, 2, 0);   // 100 %
                case SATURDAY -> day(date, 1, 1);          // 50 %
                default -> day(date, 3, 1);                // 75 %
            });
        }

        AnalyticsView view = compute(monday, monday.plusDays(13), rows);

        assertEquals(new Weekday(DayOfWeek.MONDAY, 100), view.bestWeekday());
        assertEquals(new Weekday(DayOfWeek.SATURDAY, 50), view.hardestWeekday());
    }

    @Test
    void weekdaysStayHiddenWhenOneHasOnlyOnePlannedDay() {
        LocalDate monday = LocalDate.of(2026, 11, 2);
        List<DayTaskRow> rows = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            if (i != 13) {   // the second Sunday has no plan
                rows.addAll(day(monday.plusDays(i), 2, 1));
            }
        }

        AnalyticsView view = compute(monday, monday.plusDays(13), rows);

        assertNull(view.bestWeekday());
        assertNull(view.hardestWeekday());
    }

    @Test
    void anEmptyRangeHasNoRates() {
        AnalyticsView view = AnalyticsRules.compute(DayOutcomeRules.compute(WEEK_AGO, TODAY, null, TODAY.minusDays(10), List.of()),
                DayOutcomeRules.compute(WEEK_AGO.minusDays(7), WEEK_AGO.minusDays(1), null, TODAY.minusDays(10), List.of()), 0, List.of(), Map.of());

        assertEquals(0, view.finishedDays());
        assertEquals(List.of(), view.days());
        assertNull(view.completionRate());
        assertNull(view.previousCompletionRate());
    }

    @Test
    void anAccountYoungerThanTheRangeCountsOnlyItsFinishedDays() {
        LocalDate firstDay = TODAY.minusDays(2);
        AnalyticsView view = AnalyticsRules.compute(
                DayOutcomeRules.compute(WEEK_AGO, TODAY, firstDay, TODAY, day(firstDay, 1, 1)),
                DayOutcomeRules.compute(WEEK_AGO.minusDays(7), WEEK_AGO.minusDays(1), firstDay, TODAY, List.of()), 1,
                day(firstDay, 1, 1), Map.of());

        assertEquals(2, view.finishedDays());
        assertEquals(1, view.noPlanDays());
        assertEquals(50, view.completionRate());
        assertNull(view.previousCompletionRate());
    }

    @Test
    void listsKeepThresholdsOrderAndLimitOfThree() {
        UUID[] items = {UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()};
        List<DayTaskRow> rows = new ArrayList<>();
        int[] dropped = {5, 4, 3, 2, 1};   // the fifth has one drop only: below the minimum
        for (int i = 0; i < 5; i++) {
            for (int d = 0; d < 6; d++) {
                rows.add(new DayTaskRow(WEEK_AGO.plusDays(d), "Item " + i, d >= dropped[i], items[i], 30, null));
            }
        }
        rows.add(new DayTaskRow(WEEK_AGO, "Twice", true, UUID.randomUUID(), 30, null));   // planned once: not "always done"

        AnalyticsView view = compute(WEEK_AGO, TODAY, rows);

        assertEquals(List.of("Item 0", "Item 1", "Item 2"), view.mostDropped().stream().map(Dropped::name).toList());
        assertEquals(List.of(), view.alwaysDone());
    }

    @Test
    void categoryMinutesCountDoneTasksOnlySortedAndUncategorisedIsNamed() {
        UUID work = UUID.randomUUID();
        UUID rest = UUID.randomUUID();
        UUID empty = UUID.randomUUID();
        List<DayTaskRow> rows = List.of(
                new DayTaskRow(WEEK_AGO, "Code", true, null, 120, work),
                new DayTaskRow(WEEK_AGO, "Code more", null, null, 60, work),        // untouched counts as done
                new DayTaskRow(WEEK_AGO, "Nap", true, null, 90, rest),
                new DayTaskRow(WEEK_AGO, "Skipped", false, null, 500, work),         // marked not done: left out
                new DayTaskRow(WEEK_AGO, "Misc", true, null, 30, null),
                new DayTaskRow(WEEK_AGO, "Zero", false, null, 45, empty),
                new DayTaskRow(WEEK_AGO.plusDays(1), "Nap", true, null, 120, rest));

        AnalyticsView view = AnalyticsRules.compute(DayOutcomeRules.compute(WEEK_AGO, TODAY, null, TODAY, rows),
                DayOutcomeRules.compute(WEEK_AGO.minusDays(14), WEEK_AGO.minusDays(1), null, TODAY, List.of()), 0, rows,
                Map.of(work, category("Work (renamed)", "blue"), rest, category("Rest", "purple"), empty, category("Empty", "grey")));

        assertEquals(List.of(new AnalyticsView.CategoryTotal(rest, "Rest", "purple", 210),
                new AnalyticsView.CategoryTotal(work, "Work (renamed)", "blue", 180),
                new AnalyticsView.CategoryTotal(null, "Uncategorised", null, 30)), view.categoryTotals());
        assertEquals(List.of(new AnalyticsView.CategoryMinutes(work, 180), new AnalyticsView.CategoryMinutes(rest, 90),
                new AnalyticsView.CategoryMinutes(null, 30)), view.days().get(0).categories());
        assertEquals(List.of(new AnalyticsView.CategoryMinutes(rest, 120)), view.days().get(1).categories());
        assertEquals(List.of(), view.days().get(2).categories());
    }

    private static TaskCategory category(String name, String color) {
        TaskCategory c = new TaskCategory();
        c.setName(name);
        c.setColor(color);
        return c;
    }

    private static AnalyticsView compute(LocalDate from, LocalDate to, List<DayTaskRow> rows) {
        return AnalyticsRules.compute(DayOutcomeRules.compute(from, to, null, to.plusDays(1), rows),
                DayOutcomeRules.compute(from.minusDays(14), from.minusDays(1), null, to.plusDays(1), List.of()), 0, rows, Map.of());
    }

    /** One day's tasks: dropped ones are routine item "Run", the first done one is "Read", the rest have no item. */
    private static List<DayTaskRow> day(LocalDate date, int done, int dropped) {
        List<DayTaskRow> rows = new ArrayList<>();
        for (int i = 0; i < dropped; i++) {
            rows.add(new DayTaskRow(date, "Run", false, RUN, 30, null));
        }
        for (int i = 0; i < done; i++) {
            rows.add(new DayTaskRow(date, i == 0 ? "Read" : "Other " + i, i == 0 ? true : null, i == 0 ? READ : null, 30, null));
        }
        return rows;
    }
}
