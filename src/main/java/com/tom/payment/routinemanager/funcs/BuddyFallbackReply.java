package com.tom.payment.routinemanager.funcs;

import java.util.List;

import com.tom.payment.routinemanager.service.aitools.BuddyChange;

/** The reply the server writes when Buddy changed data and then couldn't finish its own reply (F022). */
public final class BuddyFallbackReply {

    private BuddyFallbackReply() {
    }

    public static String text(List<BuddyChange> changes) {
        StringBuilder text = new StringBuilder("I made these changes, but couldn't finish my reply:\n");
        // One action can be recorded for two views (to-do and day): say it once.
        changes.stream().map(BuddyChange::summary).distinct()
                .forEach(summary -> text.append("- ").append(summary).append('\n'));
        return text.append("Ask me again if you need anything else.").toString();
    }
}
