package com.tom.payment.routinemanager.model;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A user's current email code and how many were sent (F043). The row outlives a used-up code, so the
 * send limits survive. DDL: V6__email_verification.sql.
 */
@Entity
@Table(name = "email_verification")
@Getter
@Setter
@NoArgsConstructor
public class EmailVerification {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    /** Makes the database enforce the foreign key; never read. The id above is what writes. */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_email_verification_user"))
    @JsonIgnore
    private User user;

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

    public EmailVerification(UUID userId) {
        this.userId = userId;
    }
}
