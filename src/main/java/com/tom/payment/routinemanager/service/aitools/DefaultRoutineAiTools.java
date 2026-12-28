package com.tom.payment.routinemanager.service.aitools;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import com.tom.payment.routinemanager.model.DefaultRoutine;
import com.tom.payment.routinemanager.model.RoutineTaskTemplate;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.DefaultRoutineRepository;
import com.tom.payment.routinemanager.service.DefaultRoutineService;
import com.tom.payment.routinemanager.service.TaskCategoryService;
import com.tom.payment.routinemanager.service.TaskColorService;
import com.tom.payment.routinemanager.service.UserService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DefaultRoutineAiTools {

    private static final Logger logger = LoggerFactory.getLogger(DefaultRoutineAiTools.class);

    private final DefaultRoutineService routineService;
    private final DefaultRoutineRepository defaultRoutineRepository;
    private final UserService userService;
    private final TaskColorService taskColorService;
    private final TaskCategoryService taskCategoryService;

    public record TaskInput(String name, String description, String startTime, int durationMinutes,
            @ToolParam(required = false, description = "Optional task color: a palette id (" + TaskColorService.PALETTE_IDS_HINT + "). Only set it when the user asks for a color; never use hex codes.") String color,
            @ToolParam(required = false, description = "Optional task category: the exact name of one of the user's categories. Leave empty when none fits.") String category) {}
    public record TaskUpdateInput(String taskId, String newName, String description, String startTime, Integer durationMinutes,
            @ToolParam(required = false, description = "Optional task color: a palette id (" + TaskColorService.PALETTE_IDS_HINT + "). Only set it when the user asks for a color; never use hex codes.") String color,
            @ToolParam(required = false, description = "Optional task category: the exact name of one of the user's categories. Leave empty when none fits.") String category) {}

    @Tool(description = "Add one or more tasks to a specific default routine template by defaultRoutineId. " +
            "Each task needs a name, description, startTime (HH:mm format), and durationMinutes. " +
            "Leave color empty unless the user asks for one; the app assigns colors. " +
            "Set category to the exact name of the best-fitting user category, or leave it empty when none fits. " +
            "A task may cross midnight: create ONE task with its startTime and full durationMinutes (e.g. sleep 22:00 with 480 minutes ends 06:00). Never split it.")
    public String addDefaultRoutineTasks(
            ToolContext toolContext,
            @ToolParam(description = "The UUID of the default routine") String defaultRoutineId,
            @ToolParam(description = "List of tasks to add") List<TaskInput> tasks) {
        UUID userId = BuddyToolContext.userIdOrNull(toolContext);
        if (userId == null) {
            return BuddyToolContext.NO_USER;
        }
        BuddyToolContext.countToolCall(toolContext);
        try {
            User user = userService.getUserById(userId);
            DefaultRoutine routine = defaultRoutineRepository.findById(UUID.fromString(defaultRoutineId))
                    .orElseThrow(() -> new RuntimeException("Default routine not found: " + defaultRoutineId));
            ensureOwnership(user, routine);

            Map<String, UUID> categoryIds = new HashMap<>();
            for (TaskInput input : tasks) {
                if (input.color() != null && taskColorService.paletteIdFor(input.color()).isEmpty()) {
                    return "No tasks added. " + taskColorService.unknownColorMessage(input.color());
                }
                if (hasCategory(input.category())) {
                    var found = taskCategoryService.findByName(userId, input.category());
                    if (found.isEmpty()) {
                        return "No tasks added. Unknown category '" + input.category() + "'.";
                    }
                    categoryIds.put(input.category(), found.get().getId());
                }
            }

            List<RoutineTaskTemplate> entities = tasks.stream().map(input -> {
                RoutineTaskTemplate t = new RoutineTaskTemplate();
                t.setColor(taskColorService.paletteIdFor(input.color()).orElse(null));
                t.setCategoryId(categoryIds.get(input.category()));
                t.setName(input.name());
                t.setDescription(input.description());
                t.setStartTime(LocalTime.parse(input.startTime()));
                t.setDurationMinutes(input.durationMinutes());
                return t;
            }).collect(Collectors.toList());

            routineService.addDefaultTasks(routine.getId(), entities);
            BuddyToolContext.record(toolContext, BuddyChange.routine(routine.getRoutineType(), "Added "
                    + String.join(", ", entities.stream().map(t -> BuddyChange.quotedAt(t.getName(), t.getStartTime())).toList())
                    + " to the " + routineName(routine)));
            return "Successfully added " + entities.size() + " task(s) to default routine " + defaultRoutineId + ".";
        } catch (Exception e) {
            logger.warn("Buddy tool {} failed for user {}", "addDefaultRoutineTasks", userId, e);
            return "Failed to add tasks: " + e.getMessage();
        }
    }

    @Tool(description = "Update one or more tasks in a specific default routine template by taskId. " +
            "Use taskId from the default routine, not task name. Can change name, time, duration, color (palette id) or category (exact name of one of the user's categories; empty keeps it).")
    public String updateDefaultRoutineTasks(
            ToolContext toolContext,
            @ToolParam(description = "The UUID of the default routine") String defaultRoutineId,
            @ToolParam(description = "List of task updates") List<TaskUpdateInput> updates) {
        UUID userId = BuddyToolContext.userIdOrNull(toolContext);
        if (userId == null) {
            return BuddyToolContext.NO_USER;
        }
        BuddyToolContext.countToolCall(toolContext);
        try {
            User user = userService.getUserById(userId);
            DefaultRoutine routine = defaultRoutineRepository.findById(UUID.fromString(defaultRoutineId))
                    .orElseThrow(() -> new RuntimeException("Default routine not found: " + defaultRoutineId));
            ensureOwnership(user, routine);

            List<RoutineTaskTemplate> routineTasks = routineService.tasksOf(routine);
            List<RoutineTaskTemplate> toUpdate = new ArrayList<>();
            for (TaskUpdateInput u : updates) {
                UUID taskId = UUID.fromString(u.taskId());
                RoutineTaskTemplate existing = routineTasks.stream()
                        .filter(t -> t.getId().equals(taskId))
                        .findFirst()
                        .orElseThrow(() -> new RuntimeException("Task id '" + u.taskId() + "' not found in default routine " + defaultRoutineId));

                RoutineTaskTemplate details = new RoutineTaskTemplate();
                details.setId(existing.getId());
                details.setName(u.newName() != null ? u.newName() : existing.getName());
                details.setDescription(u.description() != null ? u.description() : existing.getDescription());
                details.setStartTime(u.startTime() != null ? LocalTime.parse(u.startTime()) : existing.getStartTime());
                Integer requestedDuration = u.durationMinutes();
                details.setDurationMinutes(requestedDuration != null ? requestedDuration : existing.getDurationMinutes());
                details.setCategoryId(existing.getCategoryId());
                if (u.color() != null) {
                    var colorId = taskColorService.paletteIdFor(u.color());
                    if (colorId.isEmpty()) {
                        return "No tasks updated. " + taskColorService.unknownColorMessage(u.color());
                    }
                    details.setColor(colorId.get());
                }
                if (hasCategory(u.category())) {
                    var found = taskCategoryService.findByName(userId, u.category());
                    if (found.isEmpty()) {
                        return "No tasks updated. Unknown category '" + u.category() + "'.";
                    }
                    details.setCategoryId(found.get().getId());
                }
                toUpdate.add(details);
            }

            routineService.updateDefaultTasks(toUpdate);
            BuddyToolContext.record(toolContext, BuddyChange.routine(routine.getRoutineType(), "Changed "
                    + BuddyChange.quoted(toUpdate.stream().map(RoutineTaskTemplate::getName).toList()) + " in the " + routineName(routine)));
            return "Successfully updated " + toUpdate.size() + " task(s) in default routine " + defaultRoutineId + ".";
        } catch (Exception e) {
            logger.warn("Buddy tool {} failed for user {}", "updateDefaultRoutineTasks", userId, e);
            return "Failed to update tasks: " + e.getMessage();
        }
    }

    @Tool(description = "Delete one or more tasks from a specific default routine template by taskIds. " +
            "Use taskId from the default routine, not task name.")
    public String deleteDefaultRoutineTasks(
            ToolContext toolContext,
            @ToolParam(description = "The UUID of the default routine") String defaultRoutineId,
            @ToolParam(description = "List of task IDs to delete") List<String> taskIds) {
        UUID userId = BuddyToolContext.userIdOrNull(toolContext);
        if (userId == null) {
            return BuddyToolContext.NO_USER;
        }
        BuddyToolContext.countToolCall(toolContext);
        try {
            User user = userService.getUserById(userId);
            DefaultRoutine routine = defaultRoutineRepository.findById(UUID.fromString(defaultRoutineId))
                    .orElseThrow(() -> new RuntimeException("Default routine not found: " + defaultRoutineId));
            ensureOwnership(user, routine);

            List<UUID> requestedIds = taskIds.stream()
                    .map(UUID::fromString)
                    .collect(Collectors.toList());

            List<RoutineTaskTemplate> matching = routineService.tasksOf(routine).stream()
                    .filter(t -> requestedIds.contains(t.getId()))
                    .toList();
            List<UUID> ids = matching.stream().map(RoutineTaskTemplate::getId).collect(Collectors.toList());

            if (ids.isEmpty()) return "No matching tasks found to delete.";

            String names = BuddyChange.quoted(matching.stream().map(RoutineTaskTemplate::getName).toList());
            routineService.deleteDefaultTasks(ids);
            BuddyToolContext.record(toolContext, BuddyChange.routine(routine.getRoutineType(), "Removed " + names + " from the " + routineName(routine)));
            return "Successfully deleted " + ids.size() + " task(s) from default routine " + defaultRoutineId + ".";
        } catch (Exception e) {
            logger.warn("Buddy tool {} failed for user {}", "deleteDefaultRoutineTasks", userId, e);
            return "Failed to delete tasks: " + e.getMessage();
        }
    }

    private static String routineName(DefaultRoutine routine) {
        return (routine.getRoutineType() == DefaultRoutine.RoutineTypeEnum.WEEKEND ? "weekend" : "weekday") + " routine";
    }

    private void ensureOwnership(User user, DefaultRoutine routine) {
        if (routine.getUser() == null || !routine.getUser().getId().equals(user.getId())) {
            throw new RuntimeException("Default routine does not belong to the current user");
        }
    }

    private static boolean hasCategory(String name) {
        return name != null && !name.isBlank();
    }
}
