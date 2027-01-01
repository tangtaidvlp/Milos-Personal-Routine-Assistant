package com.tom.payment.routinemanager.model;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import lombok.Setter;

/**
 * A user's current email code and how many were sent. The row outlives a used-up code, so the send
 * limits survive.
 */
@MappedSuperclass
@Getter
@Setter
public abstract class EmailedCode {

    /** BCrypt hash of the code; null once it is used or used up. */
    @Column(name = "code_hash", length = 100)
    private String codeHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    /** Codes sent since {@link #windowStartedAt}. */
    @Column(name = "sent_count", nullable = false)
    private int sentCount;

    @Column(name = "window_started_at", nullable = false)
    private Instant windowStartedAt;
}
