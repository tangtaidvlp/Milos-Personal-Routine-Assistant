package com.tom.payment.routinemanager.dto;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Default routine chat. Only the routine's id is read: Buddy loads the routine itself (F021), so the
 * rest of what the UI sends is ignored. {@code localTime} is the user's "HH:mm" (F015); optional.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChatRequest(RoutineRef defaultRoutine, String message, String localTime) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RoutineRef(UUID id) {
    }
}
