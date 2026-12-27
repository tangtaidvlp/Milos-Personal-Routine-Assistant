package com.tom.payment.routinemanager.model;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.hibernate.annotations.BatchSize;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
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
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One to-do of a user (specs/F030-todo-list, data-model). DDL: V5__todo.sql. */
@Entity
@Table(name = "todo", indexes = @Index(name = "idx_todo_user", columnList = "user_id, completed_at"))
@Getter
@Setter
@NoArgsConstructor
public class Todo {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    /** Makes the database enforce the foreign key; never read. The id above is what writes. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_todo_user"))
    @JsonIgnore
    private User user;

    @Column(nullable = false)
    private String title;

    @Column(length = 1000)
    private String notes;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private TodoPriority priority;

    @Column(name = "duration_minutes")
    private Integer durationMinutes;

    /** A plain id like DailyTask.categoryId, cleared by TaskCategoryService on delete. */
    @Column(name = "category_id")
    private UUID categoryId;

    /** Null = open. */
    @Column(name = "completed_at")
    private OffsetDateTime completedAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    /** Batched so a whole list loads its steps in one query, also when the list itself is paged. */
    @ElementCollection
    @CollectionTable(name = "todo_step", joinColumns = @JoinColumn(name = "todo_id"))
    @OrderColumn(name = "position")
    @BatchSize(size = 500)
    private List<TodoStep> steps = new ArrayList<>();

    public boolean isDone() {
        return completedAt != null;
    }
}
