package com.tom.payment.routinemanager.dto;

import java.util.List;

/** The user's lessons, newest first, with the most they may keep. */
public record LessonListView(List<LessonView> lessons, int limit) {
}
