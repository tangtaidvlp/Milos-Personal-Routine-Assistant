package com.tom.payment.routinemanager.dto;

import com.tom.payment.routinemanager.model.AppEventKind;

/** Body of {@code POST /api/v1/users/{userId}/events}: nothing but the kind, which the controller requires (F025). */
public record AppEventRequest(AppEventKind kind) {
}
