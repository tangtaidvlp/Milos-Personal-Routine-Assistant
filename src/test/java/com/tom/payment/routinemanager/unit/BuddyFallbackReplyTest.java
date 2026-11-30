package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.funcs.BuddyBaseRules;
import com.tom.payment.routinemanager.funcs.BuddyFallbackReply;
import com.tom.payment.routinemanager.model.DefaultRoutine.RoutineTypeEnum;
import com.tom.payment.routinemanager.service.aitools.BuddyChange;

/** Rule: when Buddy's reply fails after a change, the server's text lists each change and never blames (F022). */
class BuddyFallbackReplyTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 4);

    @Test
    void oneChange() {
        String text = BuddyFallbackReply.text(List.of(BuddyChange.day(DAY, "Added \"Yoga\" (18:00) to the plan for 2026-12-04")));
        assertEquals("I made these changes, but couldn't finish my reply:\n"
                + "- Added \"Yoga\" (18:00) to the plan for 2026-12-04\n"
                + "Ask me again if you need anything else.", text);
    }

    @Test
    void manyChangesKeepTheirOrder() {
        String text = BuddyFallbackReply.text(List.of(
                BuddyChange.day(DAY, "first"),
                BuddyChange.routine(RoutineTypeEnum.DAILY, "second"),
                BuddyChange.reflection(DAY, "third")));
        assertEquals(List.of("- first", "- second", "- third"),
                text.lines().filter(l -> l.startsWith("- ")).toList());
        for (String word : BuddyBaseRules.BLAME_WORDS) {
            assertFalse(text.toLowerCase().contains(word), word);
        }
    }
}
