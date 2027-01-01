package com.tom.payment.routinemanager.service;

import java.util.UUID;

/** An email about the user's account; {@link AccountMailer} sends it once the transaction commits. */
record AccountMailEvent(UUID userId, String email, String subject, String text) {

    /** Keeps the text (it may hold a code) and the address out of any log that prints the event. */
    @Override
    public String toString() {
        return "AccountMailEvent[userId=" + userId + "]";
    }
}
