package com.tom.payment.routinemanager.funcs;

import java.util.List;

import com.tom.payment.routinemanager.service.aitools.BuddyChange;

/** The reply the server writes when Buddy changed data and then couldn't finish its own reply (F022). */
public final class BuddyFallbackReply {

    private BuddyFallbackReply() {
    }

    public static String text(List<BuddyChange> changes) {
        StringBuilder text = new StringBuilder("I made these changes, but couldn't finish my reply:\n");
        for (BuddyChange change : changes) {
            text.append("- ").append(change.summary()).append('\n');
        }
        return text.append("Ask me again if you need anything else.").toString();
    }
}
