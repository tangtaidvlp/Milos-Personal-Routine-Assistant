package com.tom.payment.routinemanager.service.aitools;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.ai.chat.model.ToolContext;

/**
 * The signed-in user, handed to Buddy's tools by the server (F021 research R1). It never goes
 * through the model, so the model can't name another user.
 */
public final class BuddyToolContext {

    public static final String USER_ID = "userId";
    public static final String TURN = "turn";
    /** What a tool replies once the message used up its tool calls: nothing is read or changed. */
    public static final String TOO_MANY_STEPS = "Not done: too many steps in one message. "
            + "Tell the user what you did so far and ask them to continue.";
    /** What a tool replies when it has no signed-in user: nothing is changed. */
    public static final String NO_USER = "Not done: no signed-in user.";

    private BuddyToolContext() {
    }

    public static Map<String, Object> of(UUID userId) {
        return Map.of(USER_ID, userId);
    }

    public static Map<String, Object> of(BuddyTurn turn) {
        return Map.of(USER_ID, turn.userId(), TURN, turn);
    }

    public static Optional<BuddyTurn> turn(ToolContext context) {
        Object value = context == null || context.getContext() == null ? null : context.getContext().get(TURN);
        return value instanceof BuddyTurn turn ? Optional.of(turn) : Optional.empty();
    }

    /** True when the tool may run: no turn (direct call) or the turn still has tool calls left. */
    public static boolean allowToolCall(ToolContext context) {
        return turn(context).map(BuddyTurn::allowToolCall).orElse(true);
    }

    /** Records a change on the message's turn, if the call came from a chat message. */
    public static void record(ToolContext context, BuddyChange change) {
        turn(context).ifPresent(t -> t.record(change));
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
