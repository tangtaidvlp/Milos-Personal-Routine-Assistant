package com.tom.payment.routinemanager.model;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A user's task category (specs/F026-task-category, data-model). Referenced by id from tasks. */
@Entity
@Getter
@Setter
@NoArgsConstructor
public class TaskCategory {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(length = 40, nullable = false)
    private String name;

    @Column(length = 32, nullable = false)
    private String color;

    @Column(length = 300)
    private String includes;

    @Column(length = 300)
    private String purpose;
}
