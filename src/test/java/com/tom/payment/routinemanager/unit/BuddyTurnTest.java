package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.config.AiCallProperties;
import com.tom.payment.routinemanager.model.DefaultRoutine.RoutineTypeEnum;
import com.tom.payment.routinemanager.service.BuddyPage;
import com.tom.payment.routinemanager.service.aitools.BuddyChange;
import com.tom.payment.routinemanager.service.aitools.BuddyTurn;

/** Rule: a turn remembers what Buddy changed, without repeats, and stops tool calls past the cap (F022). */
class BuddyTurnTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 4);

    private static BuddyTurn turn(int max) {
        return new BuddyTurn(UUID.randomUUID(), new BuddyPage.Other(), "Other", null, max);
    }

    @Test
    void changesKeepTheirOrderAndScopesAreDeduped() {
        BuddyTurn turn = turn(8);
        turn.record(BuddyChange.day(DAY, "a"));
        turn.record(BuddyChange.routine(RoutineTypeEnum.DAILY, "b"));
        turn.record(BuddyChange.day(DAY, "c"));
        turn.record(BuddyChange.day(DAY.plusDays(1), "d"));
        turn.record(BuddyChange.reflection(DAY, "e"));
        turn.record(BuddyChange.routine(RoutineTypeEnum.DAILY, "f"));
        turn.record(BuddyChange.routine(RoutineTypeEnum.WEEKEND, "g"));

        assertEquals(7, turn.changes().size());
        assertEquals("a", turn.changes().get(0).summary());
        assertEquals(java.util.List.of("a", "b", "d", "e", "g"),
                turn.changeScopes().stream().map(BuddyChange::summary).toList());
    }

    @Test
    void theNinthToolCallIsRefused() {
        BuddyTurn turn = turn(8);
        for (int i = 0; i < 8; i++) {
            assertTrue(turn.allowToolCall());
        }
        assertFalse(turn.allowToolCall());
    }

    @Test
    void theCapIsAtLeastOne() {
        assertEquals(8, new AiCallProperties(null, null, null, null).maxToolCalls());
        assertThrows(IllegalArgumentException.class, () -> new AiCallProperties(null, null, null, 0));
    }
}
