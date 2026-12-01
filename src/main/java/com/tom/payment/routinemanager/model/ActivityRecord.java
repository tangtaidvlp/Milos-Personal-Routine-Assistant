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
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One change to a day's plan (specs/F020-activity-history, data-model §4). Insert-only, saved in the
 * same transaction as the change, deleted by the retention job. References by id only.
 * DDL: db/F020-activity-history.sql.
 */
@Entity
@Table(name = "activity_record", indexes = {
        @Index(name = "ix_activity_record_user_time", columnList = "user_id, occurred_at"),
        @Index(name = "ix_activity_record_time", columnList = "occurred_at")})
@Getter
@Setter
@NoArgsConstructor
public class ActivityRecord {

    public static final int DETAIL_MAX = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    /** B018: makes the database enforce the foreign key; never read. The id above is what writes. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_activity_record_user"))
    @JsonIgnore
    private User user;

    /** The plan's date. Column is not "day": DAY is reserved in H2. */
    @Column(name = "plan_date", nullable = false)
    private LocalDate day;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ActivityKind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private ActivityActor actor;

    @Column(name = "task_id")
    private UUID taskId;

    @Column(name = "task_name")
    private String taskName;

    @Column(length = DETAIL_MAX)
    private String detail;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;
}
