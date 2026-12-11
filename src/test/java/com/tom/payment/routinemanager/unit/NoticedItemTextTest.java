package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.funcs.BuddyBaseRules;
import com.tom.payment.routinemanager.funcs.NoticedItemText;
import com.tom.payment.routinemanager.model.NoticedItem;

/** Rule: noticed-item texts are blame-free, short and name the routine item (F021 FR-007). */
class NoticedItemTextTest {

    @Test
    void everyTemplateIsBlameFreeAndShort() {
        String longName = "x".repeat(300);
        List<String> texts = List.of(
                NoticedItemText.repeatedDrop("Run 6:00", 4, 7),
                NoticedItemText.repeatedDrop(longName, 99, 99),
                NoticedItemText.noPlanDays(3, 7),
                NoticedItemText.completionChange(true, 40, 70),
                NoticedItemText.completionChange(false, 90, 50),
                NoticedItemText.alwaysDone("Read", 6),
                NoticedItemText.buddyUndone(),
                NoticedItemText.alwaysDone(longName, 7));
        for (String text : texts) {
            assertTrue(text.length() <= NoticedItem.TEXT_MAX, text);
            for (String word : BuddyBaseRules.BLAME_WORDS) {
                assertFalse(Pattern.compile("\\b" + Pattern.quote(word) + "\\b", Pattern.CASE_INSENSITIVE).matcher(text).find(),
                        word + " in: " + text);
            }
        }
        assertTrue(texts.get(0).contains("\"Run 6:00\""));
        assertFalse(texts.get(1).contains("x".repeat(100)));
    }
}
