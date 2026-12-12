package com.tom.payment.routinemanager.model;

import java.time.LocalTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Getter
@Setter
@NoArgsConstructor
public class RoutineTaskTemplate {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private String name;
    @JsonFormat(pattern = "HH:mm")
    private LocalTime startTime;
    private String description;
    private int durationMinutes;
    private String color;

    /** Task may overlap other tasks (F017). Never null in responses. */
    @Column(nullable = false, columnDefinition = "boolean not null default false")
    private Boolean overlay;

    /** The owner's task category (F026); a plain id like routineItemId, cleared by TaskCategoryService on delete. */
    @Column(name = "category_id")
    private UUID categoryId;

    @PrePersist
    void defaultOverlay() {
        if (overlay == null) {
            overlay = false;
        }
    }

    @JsonBackReference
    @ManyToOne
    @JoinColumn(name = "default_routine_id", nullable = false)
    private DefaultRoutine defaultRoutine;

    @JsonFormat(pattern = "HH:mm")
    @JsonProperty(value = "endTime", access = JsonProperty.Access.READ_ONLY)
    public LocalTime getEndTime() {
        if (startTime == null) {
            return null;
        }
        return startTime.plusMinutes(durationMinutes);
    }
}
