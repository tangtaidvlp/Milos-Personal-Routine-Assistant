package com.tom.payment.routinemanager.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Body of a to-do create or replace; only the title is required. {@code priority} is text so an unknown
 * value gets the to-do message instead of a parse error.
 */
public record TodoRequest(String title, String notes, LocalDate dueDate, String priority, Integer durationMinutes,
        UUID categoryId, List<Step> steps) {

    public record Step(String text, Boolean done) {
    }
}
