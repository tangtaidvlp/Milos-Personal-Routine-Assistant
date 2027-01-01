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

/** A user's password reset (F047): the emailed code, then the key it gave. DDL: V7__password_reset.sql. */
@Entity
@Table(name = "password_reset")
@Getter
@Setter
@NoArgsConstructor
public class PasswordReset extends EmailedCode {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    /** Makes the database enforce the foreign key; never read. The id above is what writes. */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_password_reset_user"))
    @JsonIgnore
    private User user;

    /** BCrypt hash of the key that allows one new password; null before the right code and once used. */
    @Column(name = "key_hash", length = 100)
    private String keyHash;

    @Column(name = "key_expires_at")
    private Instant keyExpiresAt;

    public PasswordReset(UUID userId) {
        this.userId = userId;
    }
}
