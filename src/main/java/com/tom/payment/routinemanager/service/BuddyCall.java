package com.tom.payment.routinemanager.service;

import com.tom.payment.routinemanager.funcs.ChatKind;

/**
 * Which Buddy call a prompt is for (specs/F015 data-model): chats have the proposeGoal tool (F013),
 * and the kind sets how long replies may be.
 */
public enum BuddyCall {

    /** The one Buddy chat (F022): its reply length follows the page in view ({@link BuddyPage#replyKind()}). */
    CHAT(true, ChatKind.DEEP),
    /** Buddy's reflection note: no tools. */
    REFLECTION_FEEDBACK(false, ChatKind.DEEP),
    /** Buddy's morning check-in (F023): no tools, a short day-to-day message. */
    CHECK_IN(false, ChatKind.DAY_TO_DAY);

    private final boolean inChat;
    private final ChatKind kind;

    BuddyCall(boolean inChat, ChatKind kind) {
        this.inChat = inChat;
        this.kind = kind;
    }

    public boolean inChat() {
        return inChat;
    }

    public ChatKind kind() {
        return kind;
    }
}
