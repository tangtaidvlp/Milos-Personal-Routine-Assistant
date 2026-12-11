package com.tom.payment.routinemanager.funcs;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.tom.payment.routinemanager.model.ActivityKind;
import com.tom.payment.routinemanager.model.ActivityRecord;
import com.tom.payment.routinemanager.model.DailyTask;

/** Which activity records an update of a daily task produces (specs/F020-activity-history, data-model §4). */
public final class ActivityChangeRules {

    private ActivityChangeRules() {
    }

    public record TaskSnapshot(String name, String description, LocalTime startTime, int durationMinutes,
            Boolean completed, String color, Boolean overlay, UUID categoryId) {

        public static TaskSnapshot of(DailyTask task) {
            return new TaskSnapshot(task.getName(), task.getDescription(), task.getStartTime(),
                    task.getDurationMinutes(), task.getCompleted(), task.getColor(), task.getOverlay(),
                    task.getCategoryId());
        }
    }

    /** {@code detail} is only set for {@link ActivityKind#CHANGED}. */
    public record Change(ActivityKind kind, String detail) {
    }

    /** A CHANGED record when any content field differs, plus DONE / NOT_DONE when completion flipped. No change: empty. */
    public static List<Change> changes(TaskSnapshot before, TaskSnapshot after) {
        List<String> parts = new ArrayList<>();
        if (!Objects.equals(before.startTime(), after.startTime())) {
            parts.add("start " + before.startTime() + "→" + after.startTime());
        }
        if (before.durationMinutes() != after.durationMinutes()) {
            parts.add("duration " + before.durationMinutes() + "→" + after.durationMinutes());
        }
        if (!Objects.equals(before.name(), after.name())) {
            parts.add("name " + before.name() + "→" + after.name());
        }
        if (!Objects.equals(before.color(), after.color())) {
            parts.add("colour");
        }
        if (!Objects.equals(before.description(), after.description())) {
            parts.add("description");
        }
        if (!Objects.equals(before.overlay(), after.overlay())) {
            parts.add("overlay");
        }
        if (!Objects.equals(before.categoryId(), after.categoryId())) {
            parts.add("category");
        }

        List<Change> result = new ArrayList<>();
        if (!parts.isEmpty()) {
            result.add(new Change(ActivityKind.CHANGED, truncate(String.join("; ", parts))));
        }
        if (!Objects.equals(before.completed(), after.completed()) && after.completed() != null) {
            result.add(new Change(after.completed() ? ActivityKind.DONE : ActivityKind.NOT_DONE, null));
        }
        return result;
    }

    private static String truncate(String detail) {
        return detail.length() <= ActivityRecord.DETAIL_MAX ? detail : detail.substring(0, ActivityRecord.DETAIL_MAX);
    }
}
