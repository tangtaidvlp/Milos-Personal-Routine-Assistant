package com.tom.payment.routinemanager.model;

import java.time.LocalTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(indexes = @Index(name = "ix_daily_task_routine", columnList = "daily_routine_id"))
@Getter
@Setter
@NoArgsConstructor
public class DailyTask {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private String name;
    private String description;
    @JsonFormat(pattern = "HH:mm")
    private LocalTime startTime;
    private int durationMinutes;
    /** Null = untouched, true = done, false = marked not done (F025). */
    private Boolean completed;
    /** Palette id or #RRGGBB (specs/F005). Null only on tasks created before F005. */
    @Column(length = 32)
    private String color;

    /** Task may overlap other tasks (F017). Never null in responses. */
    @Column(nullable = false, columnDefinition = "boolean not null default false")
    private Boolean overlay;

    /** Routine item (template task) this task was copied from (F020); not an API field, no FK. */
    @JsonIgnore
    @Column(name = "routine_item_id")
    private UUID routineItemId;

    /** The owner's task category (F026); a plain id like routineItemId, cleared by TaskCategoryService on delete. */
    @Column(name = "category_id")
    private UUID categoryId;

    /** The to-do this block schedules (F030). Read-only in the API: only scheduling and undo set it. */
    @Column(name = "todo_id", unique = true)
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private UUID todoId;

    @PrePersist
    void defaultOverlay() {
        if (overlay == null) {
            overlay = false;
        }
    }

    @JsonBackReference
    @ManyToOne
    @JoinColumn(name = "daily_routine_id", nullable = false)
    private DailyRoutine dailyRoutine;

    @JsonFormat(pattern = "HH:mm")
    @JsonProperty(value = "endTime", access = JsonProperty.Access.READ_ONLY)
    public LocalTime getEndTime() {
        if (startTime == null) {
            return null;
        }
        return startTime.plusMinutes(durationMinutes);
    }
}
