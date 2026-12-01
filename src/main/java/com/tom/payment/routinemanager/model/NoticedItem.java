package com.tom.payment.routinemanager.model;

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
import lombok.Setter;

/**
 * One pattern Buddy noticed for one user (specs/F021-buddy-shared-context, data-model §1).
 * References the user by id only. DDL: db/F021-buddy-shared-context.sql.
 */
@Entity
@Table(name = "noticed_item", uniqueConstraints = @UniqueConstraint(
        name = "ux_noticed_item_user_kind_subject", columnNames = {"user_id", "kind", "subject_key"}))
@Getter
@Setter
@NoArgsConstructor
public class NoticedItem {

    public static final int TEXT_MAX = 300;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    /** B018: makes the database enforce the foreign key; never read. The id above is what writes. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_noticed_item_user"))
    @JsonIgnore
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private NoticedKind kind;

    /** Routine item id, {@code ALL}, {@code UP} or {@code DOWN}. */
    @Column(name = "subject_key", nullable = false, length = 64)
    private String subjectKey;

    @Column(name = "subject_name")
    private String subjectName;

    @Column(nullable = false, length = TEXT_MAX)
    private String text;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private NoticedStatus status;

    @Column(name = "noticed_on", nullable = false)
    private LocalDate noticedOn;

    @Column(name = "cleared_on")
    private LocalDate clearedOn;
}
