package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.funcs.NoticedItemRules;
import com.tom.payment.routinemanager.funcs.NoticedItemRules.Changes;
import com.tom.payment.routinemanager.funcs.NoticedPatternRules.Pattern;
import com.tom.payment.routinemanager.model.NoticedItem;
import com.tom.payment.routinemanager.model.NoticedKind;
import com.tom.payment.routinemanager.model.NoticedStatus;

/** Rule: how stored noticed items follow today's patterns, clears and returns (F021 data-model §1, R8). */
class NoticedItemRulesTest {

    private static final UUID USER = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);

    @Test
    void anewPatternInsertsAnActiveItemNoticedToday() {
        Changes c = NoticedItemRules.reconcile(USER, List.of(), List.of(drop("a", "text", TODAY.minusDays(3))), TODAY);
        assertEquals(1, c.save().size());
        NoticedItem item = c.save().get(0);
        assertEquals(USER, item.getUserId());
        assertEquals(NoticedStatus.ACTIVE, item.getStatus());
        assertEquals(TODAY, item.getNoticedOn());
        assertEquals("Run", item.getSubjectName());
        assertTrue(c.delete().isEmpty());
    }

    @Test
    void anActiveItemKeepsItsDateAndRefreshesTextAndOnlyWhenChanged() {
        NoticedItem row = row(NoticedStatus.ACTIVE, TODAY.minusDays(2), null);
        Changes same = NoticedItemRules.reconcile(USER, List.of(row), List.of(drop("a", "old text", TODAY)), TODAY);
        assertTrue(same.save().isEmpty());

        Changes changed = NoticedItemRules.reconcile(USER, List.of(row), List.of(drop("a", "new text", TODAY)), TODAY);
        assertEquals(List.of(row), changed.save());
        assertEquals("new text", row.getText());
        assertEquals(TODAY.minusDays(2), row.getNoticedOn());
    }

    @Test
    void anActiveItemWhosePatternIsGoneIsDeleted() {
        NoticedItem row = row(NoticedStatus.ACTIVE, TODAY.minusDays(2), null);
        Changes c = NoticedItemRules.reconcile(USER, List.of(row), List.of(), TODAY);
        assertEquals(List.of(row), c.delete());
    }

    @Test
    void aClearedItemReturnsOnlyWithEnoughEvidenceAfterTheClear() {
        LocalDate cleared = TODAY.minusDays(3);
        NoticedItem row = row(NoticedStatus.CLEARED, TODAY.minusDays(6), cleared);

        // 3 drops, only 2 after the clear: stays cleared.
        Pattern old = drop("a", "text", cleared.minusDays(1), cleared.plusDays(1), cleared.plusDays(2));
        Changes stays = NoticedItemRules.reconcile(USER, List.of(row), List.of(old), TODAY);
        assertTrue(stays.save().isEmpty() && stays.delete().isEmpty());
        assertEquals(NoticedStatus.CLEARED, row.getStatus());

        // Evidence on the clear day itself does not count.
        Pattern onDay = drop("a", "text", cleared, cleared.plusDays(1), cleared.plusDays(2));
        NoticedItemRules.reconcile(USER, List.of(row), List.of(onDay), TODAY);
        assertEquals(NoticedStatus.CLEARED, row.getStatus());

        // 3 after the clear: active again with a new date.
        Pattern fresh = drop("a", "text", cleared.plusDays(1), cleared.plusDays(2), cleared.plusDays(3));
        Changes back = NoticedItemRules.reconcile(USER, List.of(row), List.of(fresh), TODAY);
        assertEquals(List.of(row), back.save());
        assertEquals(NoticedStatus.ACTIVE, row.getStatus());
        assertEquals(TODAY, row.getNoticedOn());
        assertNull(row.getClearedOn());
    }

    @Test
    void completionChangeComesBackOnlyWhenAllSevenDaysAreAfterTheClear() {
        LocalDate cleared = TODAY.minusDays(3);
        NoticedItem row = row(NoticedStatus.CLEARED, TODAY.minusDays(9), cleared);
        row.setKind(NoticedKind.COMPLETION_CHANGE);
        row.setSubjectKey("DOWN");
        List<LocalDate> week = java.util.stream.IntStream.rangeClosed(1, 7).mapToObj(TODAY.minusDays(7)::plusDays).toList();
        Pattern p = new Pattern(NoticedKind.COMPLETION_CHANGE, "DOWN", null, week, 7, "text");

        NoticedItemRules.reconcile(USER, List.of(row), List.of(p), TODAY);
        assertEquals(NoticedStatus.CLEARED, row.getStatus());

        row.setClearedOn(TODAY.minusDays(8));
        NoticedItemRules.reconcile(USER, List.of(row), List.of(p), TODAY);
        assertEquals(NoticedStatus.ACTIVE, row.getStatus());
    }

    @Test
    void aClearedItemWithNoPatternIsDeletedAfterSevenDays() {
        NoticedItem recent = row(NoticedStatus.CLEARED, TODAY.minusDays(20), TODAY.minusDays(7));
        NoticedItem old = row(NoticedStatus.CLEARED, TODAY.minusDays(20), TODAY.minusDays(8));
        assertTrue(NoticedItemRules.reconcile(USER, List.of(recent), List.of(), TODAY).delete().isEmpty());
        assertEquals(List.of(old), NoticedItemRules.reconcile(USER, List.of(old), List.of(), TODAY).delete());
    }

    // ---------- helpers ----------

    private static Pattern drop(String key, String text, LocalDate... evidence) {
        return new Pattern(NoticedKind.REPEATED_DROP, key, "Run", List.of(evidence), 3, text);
    }

    private static NoticedItem row(NoticedStatus status, LocalDate noticedOn, LocalDate clearedOn) {
        NoticedItem item = new NoticedItem();
        item.setUserId(USER);
        item.setKind(NoticedKind.REPEATED_DROP);
        item.setSubjectKey("a");
        item.setSubjectName("Run");
        item.setText("old text");
        item.setStatus(status);
        item.setNoticedOn(noticedOn);
        item.setClearedOn(clearedOn);
        return item;
    }
}
