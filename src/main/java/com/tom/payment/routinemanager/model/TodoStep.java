package com.tom.payment.routinemanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** One checklist step of a to-do; its position is the list order. */
@Embeddable
public record TodoStep(
        @Column(name = "step_text", nullable = false) String text,
        @Column(nullable = false) boolean done) {
}
