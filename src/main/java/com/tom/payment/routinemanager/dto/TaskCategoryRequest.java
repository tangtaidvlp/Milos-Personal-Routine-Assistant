package com.tom.payment.routinemanager.dto;

/** Body of create/update task category (contracts/categories-api.md). */
public record TaskCategoryRequest(String name, String color, String includes, String purpose) {}
