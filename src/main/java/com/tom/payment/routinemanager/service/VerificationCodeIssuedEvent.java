package com.tom.payment.routinemanager.service;

import java.util.UUID;

/** A new code was stored; {@link VerificationMailer} sends it once the transaction commits. */
record VerificationCodeIssuedEvent(UUID userId, String email, String code) {

    /** Keeps the code and the address out of any log that prints the event. */
    @Override
    public String toString() {
        return "VerificationCodeIssuedEvent[userId=" + userId + "]";
    }
}
