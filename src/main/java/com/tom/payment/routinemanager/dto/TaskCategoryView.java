package com.tom.payment.routinemanager.dto;

import java.util.UUID;

import com.tom.payment.routinemanager.model.TaskCategory;

public record TaskCategoryView(UUID id, String name, String color, String includes, String purpose) {

    public static TaskCategoryView of(TaskCategory c) {
        return new TaskCategoryView(c.getId(), c.getName(), c.getColor(), c.getIncludes(), c.getPurpose());
    }
}
