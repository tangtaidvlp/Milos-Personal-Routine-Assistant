package com.tom.payment.routinemanager.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.config.TaskPaletteProperties;
import com.tom.payment.routinemanager.dto.TaskCategoryRequest;
import com.tom.payment.routinemanager.model.TaskCategory;
import com.tom.payment.routinemanager.repository.DailyTaskRepository;
import com.tom.payment.routinemanager.repository.RoutineTaskTemplateRepository;
import com.tom.payment.routinemanager.repository.TaskCategoryRepository;
import com.tom.payment.routinemanager.repository.TodoRepository;

import lombok.RequiredArgsConstructor;

/** A user's task categories (specs/F026-task-category). Every lookup is scoped by the owner. */
@Service
@RequiredArgsConstructor
public class TaskCategoryService {

    public static final int MAX_CATEGORIES = 30;
    private static final int NAME_MAX = 40;
    private static final int TEXT_MAX = 300;

    private static final List<TaskCategoryRequest> DEFAULTS = List.of(
            new TaskCategoryRequest("Work & Study", "blue",
                    "Job tasks, meetings, coding, studying, side projects, skill building",
                    "High-focus cognitive output and career/academic progress"),
            new TaskCategoryRequest("Health & Fitness", "green",
                    "Workouts, stretching, sports, walking, hygiene, medical/self-care routines",
                    "Physical maintenance and energy generation"),
            new TaskCategoryRequest("Meals & Nutrition", "orange",
                    "Breakfast, lunch, dinner, snacks, coffee/tea, meal prep",
                    "Daily biological anchors that structure morning, midday and evening blocks"),
            new TaskCategoryRequest("Life Caring", "slate",
                    "Chores, groceries, bills, commuting, personal admin",
                    "Necessary daily logistics that keep life running smoothly"),
            new TaskCategoryRequest("Rest & Leisure", "purple",
                    "Sleep, naps, short breaks, gaming, movies, hobbies, time with friends or family",
                    "Mental recovery, downtime and social recharging"));

    private final TaskCategoryRepository repository;
    private final DailyTaskRepository dailyTaskRepository;
    private final RoutineTaskTemplateRepository routineTaskTemplateRepository;
    private final TodoRepository todoRepository;
    private final TaskPaletteProperties palette;
    private final TaskColorService colorService;

    @Transactional
    public void seedDefaults(UUID userId) {
        DEFAULTS.forEach(d -> repository.save(build(userId, d)));
    }

    @Transactional(readOnly = true)
    public List<TaskCategory> list(UUID userId) {
        return repository.findByUserIdOrderByNameAsc(userId);
    }

    @Transactional(readOnly = true)
    public Map<UUID, String> namesById(UUID userId) {
        return list(userId).stream().collect(Collectors.toMap(TaskCategory::getId, TaskCategory::getName));
    }

    @Transactional
    public TaskCategory create(UUID userId, TaskCategoryRequest request) {
        TaskCategory category = build(userId, request);
        long count = repository.countByUserId(userId);
        if (count >= MAX_CATEGORIES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Max " + MAX_CATEGORIES + " categories");
        }
        if (category.getColor() == null) {
            category.setColor(colorService.nextColor((int) count));
        }
        requireNameFree(userId, category.getName(), null);
        return repository.save(category);
    }

    @Transactional
    public TaskCategory update(UUID userId, UUID categoryId, TaskCategoryRequest request) {
        TaskCategory category = requireFound(userId, categoryId);
        TaskCategory value = build(userId, request);
        requireNameFree(userId, value.getName(), categoryId);
        category.setName(value.getName());
        if (value.getColor() != null) {
            category.setColor(value.getColor());
        }
        category.setIncludes(value.getIncludes());
        category.setPurpose(value.getPurpose());
        return repository.save(category);
    }

    /** Tasks and to-dos in the category become uncategorised. Done here, not by the FK, so H2 tests behave like PostgreSQL. */
    @Transactional
    public void delete(UUID userId, UUID categoryId) {
        TaskCategory category = requireFound(userId, categoryId);
        dailyTaskRepository.clearCategory(categoryId);
        routineTaskTemplateRepository.clearCategory(categoryId);
        todoRepository.clearCategory(categoryId);
        repository.delete(category);
    }

    /** 400 when any non-null id is not one of the owner's categories. */
    @Transactional(readOnly = true)
    public void requireOwned(UUID userId, Collection<UUID> ids) {
        List<UUID> wanted = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (wanted.isEmpty()) {
            return;
        }
        var owned = repository.findAllById(wanted).stream()
                .filter(c -> c.getUserId().equals(userId)).map(TaskCategory::getId).collect(Collectors.toSet());
        if (!owned.containsAll(wanted)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown category");
        }
    }

    @Transactional(readOnly = true)
    public Optional<TaskCategory> findByName(UUID userId, String name) {
        return repository.findByUserIdAndNameIgnoreCase(userId, name.trim());
    }

    private TaskCategory requireFound(UUID userId, UUID categoryId) {
        return repository.findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Category not found"));
    }

    private void requireNameFree(UUID userId, String name, UUID exceptId) {
        boolean taken = repository.findByUserIdAndNameIgnoreCase(userId, name)
                .filter(c -> !c.getId().equals(exceptId)).isPresent();
        if (taken) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Category name already exists");
        }
    }

    private TaskCategory build(UUID userId, TaskCategoryRequest request) {
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty() || name.length() > NAME_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name is required, 1-" + NAME_MAX + " characters");
        }
        if (request.color() != null && palette.byId(request.color()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown colour '" + request.color() + "'");
        }
        TaskCategory category = new TaskCategory();
        category.setColor(request.color());
        category.setUserId(userId);
        category.setName(name);
        category.setIncludes(optionalText(request.includes(), "Includes"));
        category.setPurpose(optionalText(request.purpose(), "Purpose"));
        return category;
    }

    private static String optionalText(String text, String field) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.length() > TEXT_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " is at most " + TEXT_MAX + " characters");
        }
        return trimmed;
    }
}
