package com.tom.payment.routinemanager.service.aitools;

import java.util.Map;
import java.util.UUID;

import org.springframework.ai.chat.model.ToolContext;

/**
 * The signed-in user, handed to Buddy's tools by the server (F021 research R1). It never goes
 * through the model, so the model can't name another user.
 */
public final class BuddyToolContext {

    public static final String USER_ID = "userId";
    /** What a tool replies when it has no signed-in user: nothing is changed. */
    public static final String NO_USER = "Not done: no signed-in user.";

    private BuddyToolContext() {
    }

    public static Map<String, Object> of(UUID userId) {
        return Map.of(USER_ID, userId);
    }

    /** @throws IllegalStateException when the context has no valid user id (the tool then refuses) */
    public static UUID userId(ToolContext context) {
        Object value = context == null || context.getContext() == null ? null : context.getContext().get(USER_ID);
        if (value instanceof UUID id) {
            return id;
        }
        throw new IllegalStateException("No signed-in user in the tool context");
    }

    /** Like {@link #userId} but null instead of throwing, for tools that reply {@link #NO_USER}. */
    public static UUID userIdOrNull(ToolContext context) {
        try {
            return userId(context);
        } catch (IllegalStateException e) {
            return null;
        }
    }
}
