package com.tom.payment.routinemanager.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.tom.payment.routinemanager.model.Lesson;

/** One lesson as the API returns it (specs/F029 contracts/lessons-api.md). */
public record LessonView(UUID id, String text, OffsetDateTime createdAt, OffsetDateTime updatedAt) {

    public static LessonView of(Lesson lesson) {
        return new LessonView(lesson.getId(), lesson.getText(), lesson.getCreatedAt(), lesson.getUpdatedAt());
    }
}
