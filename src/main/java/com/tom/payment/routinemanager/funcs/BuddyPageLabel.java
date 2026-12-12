package com.tom.payment.routinemanager.funcs;

import com.tom.payment.routinemanager.model.DefaultRoutine.RoutineTypeEnum;
import com.tom.payment.routinemanager.service.BuddyPage;

/**
 * Short label of the page a message was sent from, stored with it and put in front of it when the
 * history is replayed (F022). Built from the validated page, never from user text.
 */
public final class BuddyPageLabel {

    private BuddyPageLabel() {
    }

    /** The text with its page label in front, or the text alone when there is no label. */
    public static String tag(String label, String text) {
        return label == null ? text : "[" + label + "] " + text;
    }

    /** @param routineType type of the default routine when the page is one (the page itself only has its id) */
    public static String of(BuddyPage page, RoutineTypeEnum routineType) {
        return switch (page) {
            case BuddyPage.Today p -> "Today " + p.date();
            case BuddyPage.Reflection p -> "Reflection " + p.date();
            case BuddyPage.DefaultRoutine p -> routineType == null ? "Default routine" : "Default routine " + routineType;
            case BuddyPage.PersonalTarget p -> "Personal Setting";
            case BuddyPage.Other p -> "Other";
        };
    }
}
