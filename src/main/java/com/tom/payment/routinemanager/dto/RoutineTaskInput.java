package com.tom.payment.routinemanager.dto;

import java.time.LocalTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * One task in a {@link TaskChangesRequest}. {@code id} is required on update and ignored on create.
 * {@code categoryId} always replaces on update (null = uncategorised). A null {@code overlay} is false on create and keeps the stored value on update. {@code completed} applies to
 * daily tasks only (null is untouched on create and keeps the stored value on update); default routines ignore it.
 * {@code todoId} applies to daily creates only: it restores a to-do link (undo), else it is ignored.
 */
public record RoutineTaskInput(
        UUID id,
        String name,
        String description,
        @JsonFormat(pattern = "HH:mm") LocalTime startTime,
        Integer durationMinutes,
        String color,
        Boolean overlay,
        Boolean completed,
        UUID categoryId,
        UUID todoId) {}
