package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.funcs.BuddyPageLabel;
import com.tom.payment.routinemanager.model.DefaultRoutine.RoutineTypeEnum;
import com.tom.payment.routinemanager.service.BuddyPage;

/** Rule: the label stored with a message is built from the validated page and stays short (F022). */
class BuddyPageLabelTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 4);

    @Test
    void everyPageHasItsLabel() {
        assertEquals("Today 2026-12-04", BuddyPageLabel.of(new BuddyPage.Today(DAY), null));
        assertEquals("Reflection 2026-12-04", BuddyPageLabel.of(new BuddyPage.Reflection(DAY, null), null));
        assertEquals("Default routine WEEKEND", BuddyPageLabel.of(new BuddyPage.DefaultRoutine(UUID.randomUUID()), RoutineTypeEnum.WEEKEND));
        assertEquals("Personal Setting", BuddyPageLabel.of(new BuddyPage.PersonalTarget(), null));
        assertEquals("Other", BuddyPageLabel.of(new BuddyPage.Other(), null));
    }

    @Test
    void labelsFitTheColumn() {
        for (String label : new String[] {
                BuddyPageLabel.of(new BuddyPage.Reflection(DAY, null), null),
                BuddyPageLabel.of(new BuddyPage.DefaultRoutine(UUID.randomUUID()), RoutineTypeEnum.DAILY)}) {
            assertTrue(label.length() <= 64);
        }
    }
}
