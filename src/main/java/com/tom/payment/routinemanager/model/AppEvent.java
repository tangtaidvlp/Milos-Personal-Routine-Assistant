package com.tom.payment.routinemanager.model;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One usage event (specs/F025-usage-analytics, data-model). Insert-only, deliberately has no free-text column.
 * References the user by id only. DDL: V2__usage_analytics.sql.
 */
@Entity
@Table(name = "app_event", indexes = {
        @Index(name = "ix_app_event_user_time", columnList = "user_id, occurred_at"),
        @Index(name = "ix_app_event_time", columnList = "occurred_at")})
@Getter
@Setter
@NoArgsConstructor
public class AppEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    /** Makes the database enforce the foreign key; never read. The id above is what writes. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_app_event_user"))
    @JsonIgnore
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private AppEventKind kind;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    /** The user's local date and time when it happened. */
    @Column(name = "local_date", nullable = false)
    private LocalDate localDate;

    @Column(name = "local_time", nullable = false)
    private LocalTime localTime;
}
