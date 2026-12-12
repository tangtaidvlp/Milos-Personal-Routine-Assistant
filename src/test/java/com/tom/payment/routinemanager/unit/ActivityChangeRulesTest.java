package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.funcs.ActivityChangeRules;
import com.tom.payment.routinemanager.funcs.ActivityChangeRules.Change;
import com.tom.payment.routinemanager.funcs.ActivityChangeRules.TaskSnapshot;
import com.tom.payment.routinemanager.model.ActivityKind;
import com.tom.payment.routinemanager.model.ActivityRecord;

/** Which records one task update produces (F020). */
class ActivityChangeRulesTest {

    private static final TaskSnapshot RUN = new TaskSnapshot("Run", "Park", LocalTime.of(6, 0), 30, false, "green", false, null);

    @Test
    void completionFlipsAreDoneAndNotDone() {
        assertEquals(List.of(new Change(ActivityKind.DONE, null)), ActivityChangeRules.changes(RUN, done(RUN, true)));
        assertEquals(List.of(new Change(ActivityKind.NOT_DONE, null)),
                ActivityChangeRules.changes(done(RUN, true), RUN));
    }

    @Test
    void aTimeChangeListsStartAndDuration() {
        TaskSnapshot after = new TaskSnapshot("Run", "Park", LocalTime.of(7, 0), 45, false, "green", false, null);
        assertEquals(List.of(new Change(ActivityKind.CHANGED, "start 06:00→07:00; duration 30→45")),
                ActivityChangeRules.changes(RUN, after));
    }

    @Test
    void aRenameListsTheOldAndNewName() {
        TaskSnapshot after = new TaskSnapshot("Jog", "Park", LocalTime.of(6, 0), 30, false, "green", false, null);
        assertEquals(List.of(new Change(ActivityKind.CHANGED, "name Run→Jog")), ActivityChangeRules.changes(RUN, after));
    }

    @Test
    void colourDescriptionAndOverlayAreListedByName() {
        TaskSnapshot after = new TaskSnapshot("Run", "Track", LocalTime.of(6, 0), 30, false, "blue", true, null);
        assertEquals(List.of(new Change(ActivityKind.CHANGED, "colour; description; overlay")),
                ActivityChangeRules.changes(RUN, after));
    }

    @Test
    void aCategoryChangeIsListedAsCategory() {
        TaskSnapshot after = new TaskSnapshot("Run", "Park", LocalTime.of(6, 0), 30, false, "green", false,
                java.util.UUID.randomUUID());
        assertEquals(List.of(new Change(ActivityKind.CHANGED, "category")), ActivityChangeRules.changes(RUN, after));
        assertEquals(List.of(new Change(ActivityKind.CHANGED, "category")), ActivityChangeRules.changes(after, RUN));
    }

    @Test
    void aTimeChangeAndCompletionGiveTwoRecords() {
        TaskSnapshot after = new TaskSnapshot("Run", "Park", LocalTime.of(7, 0), 30, true, "green", false, null);
        assertEquals(List.of(new Change(ActivityKind.CHANGED, "start 06:00→07:00"), new Change(ActivityKind.DONE, null)),
                ActivityChangeRules.changes(RUN, after));
    }

    @Test
    void untouchedToDoneAndToNotDoneGiveRecordsButBackToUntouchedGivesNone() {
        TaskSnapshot untouched = done(RUN, null);
        assertEquals(List.of(new Change(ActivityKind.DONE, null)), ActivityChangeRules.changes(untouched, done(RUN, true)));
        assertEquals(List.of(new Change(ActivityKind.NOT_DONE, null)), ActivityChangeRules.changes(untouched, done(RUN, false)));
        assertTrue(ActivityChangeRules.changes(done(RUN, true), untouched).isEmpty());
    }

    @Test
    void noDifferenceGivesNothing() {
        assertTrue(ActivityChangeRules.changes(RUN, RUN).isEmpty());
    }

    @Test
    void theDetailIsCutToTheColumnSize() {
        TaskSnapshot before = new TaskSnapshot("a".repeat(255), null, LocalTime.of(6, 0), 30, false, null, false, null);
        TaskSnapshot after = new TaskSnapshot("b".repeat(255), null, LocalTime.of(6, 0), 30, false, null, false, null);
        String detail = ActivityChangeRules.changes(before, after).get(0).detail();
        assertEquals(ActivityRecord.DETAIL_MAX, detail.length());
    }

    private static TaskSnapshot done(TaskSnapshot s, Boolean completed) {
        return new TaskSnapshot(s.name(), s.description(), s.startTime(), s.durationMinutes(), completed, s.color(),
                s.overlay(), s.categoryId());
    }
}
