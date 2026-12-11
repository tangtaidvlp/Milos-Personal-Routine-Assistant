package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.dto.DayOutcomesView;
import com.tom.payment.routinemanager.dto.DayOutcomesView.Day;
import com.tom.payment.routinemanager.dto.DayOutcomesView.RoutineItem;
import com.tom.payment.routinemanager.dto.DayOutcomesView.Status;
import com.tom.payment.routinemanager.funcs.DayOutcomeRules;
import com.tom.payment.routinemanager.funcs.DayTaskRow;

/** Day outcomes computed from the plan (F020). */
class DayOutcomeRulesTest {

    private static final LocalDate D11 = LocalDate.of(2026, 11, 11);
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);
    private static final UUID RUN = UUID.randomUUID();
    private static final UUID READ = UUID.randomUUID();

    @Test
    void tasksSplitIntoDoneAndDropped() {
        DayOutcomesView view = DayOutcomeRules.compute(D11, D11, null, TODAY, List.of(
                row(D11, "Read", true, READ), row(D11, "Run", false, RUN), row(D11, "Call mum", false, null)));

        Day day = view.days().get(0);
        assertEquals(Status.PLANNED, day.status());
        assertEquals(List.of("Read"), day.done().stream().map(t -> t.name()).toList());
        assertEquals(List.of("Run", "Call mum"), day.dropped().stream().map(t -> t.name()).toList());
    }

    @Test
    void anUntouchedTaskCountsAsDone() {
        DayOutcomesView view = DayOutcomeRules.compute(D11, D11, null, TODAY, List.of(
                row(D11, "Read", null, READ), row(D11, "Run", false, RUN)));

        Day day = view.days().get(0);
        assertEquals(List.of("Read"), day.done().stream().map(t -> t.name()).toList());
        assertEquals(List.of("Run"), day.dropped().stream().map(t -> t.name()).toList());
        assertEquals(List.of(new RoutineItem(RUN, "Run", 1, 0, 1), new RoutineItem(READ, "Read", 1, 1, 0)),
                view.routineItems());
    }

    @Test
    void aDayWithoutTasksHasNoPlan() {
        DayOutcomesView view = DayOutcomeRules.compute(D11, D11.plusDays(1), null, TODAY,
                List.of(row(D11, "Read", true, READ)));

        assertEquals(List.of(Status.PLANNED, Status.NO_PLAN), view.days().stream().map(Day::status).toList());
        assertEquals(List.of(D11, D11.plusDays(1)), view.days().stream().map(Day::date).toList());
    }

    @Test
    void theRangeEndsYesterdayAndStartsAtTheFirstDay() {
        DayOutcomesView view = DayOutcomeRules.compute(D11, TODAY.plusDays(3), LocalDate.of(2026, 11, 15), TODAY, List.of());

        assertEquals(LocalDate.of(2026, 11, 15), view.from());
        assertEquals(TODAY.minusDays(1), view.to());
        assertEquals(3, view.days().size());
    }

    @Test
    void nothingLeftInTheRangeGivesAnEmptyAnswer() {
        assertTrue(DayOutcomeRules.compute(TODAY, TODAY.plusDays(2), null, TODAY, List.of()).days().isEmpty());
        assertTrue(DayOutcomeRules.compute(D11, D11.plusDays(2), TODAY, TODAY, List.of()).days().isEmpty());
    }

    @Test
    void aMissingFirstDayHasNoLowerBound() {
        DayOutcomesView view = DayOutcomeRules.compute(D11, D11, null, TODAY, List.of());
        assertEquals(1, view.days().size());
    }

    @Test
    void routineItemsCountPlannedDoneDroppedWithTheLatestName() {
        DayOutcomesView view = DayOutcomeRules.compute(D11, D11.plusDays(2), null, TODAY, List.of(
                row(D11, "Run 6:00", false, RUN), row(D11.plusDays(1), "Run 6:00", true, RUN),
                row(D11.plusDays(2), "Run 7:00", false, RUN), row(D11, "Read", true, READ),
                row(D11, "Call mum", false, null)));

        assertEquals(List.of(new RoutineItem(RUN, "Run 7:00", 3, 1, 2), new RoutineItem(READ, "Read", 1, 1, 0)),
                view.routineItems());
    }

    @Test
    void itemsAreOrderedByDroppedThenName() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        DayOutcomesView view = DayOutcomeRules.compute(D11, D11, null, TODAY, List.of(
                row(D11, "Zed", true, a), row(D11, "Alpha", true, b), row(D11, "Mid", false, c)));

        assertEquals(List.of("Mid", "Alpha", "Zed"), view.routineItems().stream().map(RoutineItem::name).toList());
    }

    private static DayTaskRow row(LocalDate date, String name, Boolean completed, UUID item) {
        return new DayTaskRow(date, name, completed, item, 30, null);
    }
}
