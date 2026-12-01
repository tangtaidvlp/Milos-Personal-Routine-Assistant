package com.tom.payment.routinemanager.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One user's morning check-in for one local day (specs/F023-morning-check-in, data-model §1): the claim,
 * the state and the visit record. References the user by id only. DDL: db/F023-morning-check-in.sql.
 */
@Entity
@Table(name = "buddy_check_in", uniqueConstraints = @UniqueConstraint(
        name = "ux_buddy_check_in_user_day", columnNames = {"user_id", "check_date"}))
@Getter
@NoArgsConstructor
public class BuddyCheckIn {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    /** B018: makes the database enforce the foreign key; never read. The id above is what writes. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_buddy_check_in_user"))
    @JsonIgnore
    private User user;

    /** The user's local day. Column is not "day": DAY is reserved in H2. */
    @Column(name = "check_date", nullable = false)
    private LocalDate day;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private CheckInStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "claimed_at", nullable = false)
    private Instant claimedAt;

    public BuddyCheckIn(UUID userId, LocalDate day, CheckInStatus status, int attempts, Instant claimedAt) {
        this.userId = userId;
        this.day = day;
        this.status = status;
        this.attempts = attempts;
        this.claimedAt = claimedAt;
    }
}
