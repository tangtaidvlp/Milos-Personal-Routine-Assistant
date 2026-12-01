package com.tom.payment.routinemanager.service.aitools;

/** A message used up its tool calls (F022). Thrown by a tool so Spring AI's tool loop ends instead of looping on. */
public class BuddyTurnLimitException extends RuntimeException {

    public BuddyTurnLimitException() {
        super("Too many tool calls in one message");
    }
}
