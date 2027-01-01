package com.tom.payment.routinemanager.model;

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

/** The code that proves a new user's address (F043). DDL: V6__email_verification.sql. */
@Entity
@Table(name = "email_verification")
@Getter
@Setter
@NoArgsConstructor
public class EmailVerification extends EmailedCode {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    /** Makes the database enforce the foreign key; never read. The id above is what writes. */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_email_verification_user"))
    @JsonIgnore
    private User user;

    public EmailVerification(UUID userId) {
        this.userId = userId;
    }
}
