package com.tom.payment.routinemanager.service.aitools;

import java.time.LocalDate;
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

import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.DailyRoutine;
import com.tom.payment.routinemanager.model.DailyTask;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.DailyRoutineRepository;
import com.tom.payment.routinemanager.service.DailyRoutineService;
import com.tom.payment.routinemanager.service.TaskCategoryService;
import com.tom.payment.routinemanager.service.TaskColorService;
import com.tom.payment.routinemanager.service.UserService;
import com.tom.payment.routinemanager.service.UserTimeService;
import com.tom.payment.routinemanager.funcs.DayRules;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DailyRoutineAiTools {

    private static final Logger logger = LoggerFactory.getLogger(DailyRoutineAiTools.class);

    private final DailyRoutineService dailyRoutineService;
    private final UserService userService;
    private final DailyRoutineRepository dailyRoutineRepository;
    private final TaskColorService taskColorService;
    private final TaskCategoryService taskCategoryService;
    private final UserTimeService userTimeService;

    public record DailyTaskInput(String name, String description, String startTime, int durationMinutes, boolean completed,
            @ToolParam(required = false, description = "Optional task color: a palette id (" + TaskColorService.PALETTE_IDS_HINT + "). Only set it when the user asks for a color; never use hex codes.") String color,
            @ToolParam(required = false, description = "Optional task category: the exact name of one of the user's categories. Leave empty when none fits.") String category) {}
    public record DailyTaskUpdateInput(String taskId, String newName, String description, String startTime, Integer durationMinutes, Boolean completed,
            @ToolParam(required = false, description = "Optional task color: a palette id (" + TaskColorService.PALETTE_IDS_HINT + "). Only set it when the user asks for a color; never use hex codes.") String color,
            @ToolParam(required = false, description = "Optional task category: the exact name of one of the user's categories. Leave empty when none fits.") String category) {}

    @Tool(description = "Add one or more tasks to the user's daily routine for a specific date. " +
            "The date must be in yyyy-MM-dd format. Each task needs name, description, startTime (HH:mm), durationMinutes, and completed status. " +
            "Leave color empty unless the user asks for one; the app assigns colors. " +
            "Set category to the exact name of the best-fitting user category, or leave it empty when none fits. " +
            "A task may cross midnight: create ONE task with its startTime and full durationMinutes (e.g. sleep 22:00 with 480 minutes ends 06:00). Never split it.")
    public String addDailyTasks(
            ToolContext toolContext,
            @ToolParam(description = "The date in yyyy-MM-dd format") String date,
            @ToolParam(description = "List of daily tasks to add") List<DailyTaskInput> tasks) {
        UUID userId = BuddyToolContext.userIdOrNull(toolContext);
        if (userId == null) {
            return BuddyToolContext.NO_USER;
        }
        BuddyToolContext.countToolCall(toolContext);
        try {
            User user = userService.getUserById(userId);
            LocalDate targetDate = LocalDate.parse(date);
            if (DayRules.isPast(targetDate, userTimeService.today(user))) {
                return "Cannot add new scheduled tasks to a past daily routine (" + date + ") — that day has already passed.";
            }
            DailyRoutine routine = dailyRoutineRepository.findByUserAndDate(user, targetDate)
                    .orElseThrow(() -> new RuntimeException("Daily routine not found for date: " + date));

            Map<String, UUID> categoryIds = new HashMap<>();
            for (DailyTaskInput input : tasks) {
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

            List<DailyTask> entities = tasks.stream().map(input -> {
                DailyTask t = new DailyTask();
                t.setColor(taskColorService.paletteIdFor(input.color()).orElse(null));
                t.setCategoryId(categoryIds.get(input.category()));
                t.setName(input.name());
                t.setDescription(input.description());
                t.setStartTime(LocalTime.parse(input.startTime()));
                t.setDurationMinutes(input.durationMinutes());
                t.setCompleted(input.completed() ? Boolean.TRUE : null);
                return t;
            }).collect(Collectors.toList());

            dailyRoutineService.addDailyTasks(routine.getId(), entities, ActivityActor.BUDDY);
            BuddyToolContext.record(toolContext, BuddyChange.day(targetDate, "Added "
                    + String.join(", ", entities.stream().map(t -> BuddyChange.quotedAt(t.getName(), t.getStartTime())).toList())
                    + " to the plan for " + date));
            return "Successfully added " + entities.size() + " task(s) to daily routine for " + date + ".";
        } catch (Exception e) {
            logger.warn("Buddy tool {} failed for user {}", "addDailyTasks", userId, e);
            return "Failed to add daily tasks: " + e.getMessage();
        }
    }

    @Tool(description = "Copy the user's default routine into a day that has no tasks yet. " +
            "Use it only when the user agrees to it. A day that already has tasks is refused; today and future days only.")
    public String copyRoutineToDay(
            ToolContext toolContext,
            @ToolParam(description = "The date in yyyy-MM-dd format") String date) {
        UUID userId = BuddyToolContext.userIdOrNull(toolContext);
        if (userId == null) {
            return BuddyToolContext.NO_USER;
        }
        BuddyToolContext.countToolCall(toolContext);
        try {
            User user = userService.getUserById(userId);
            LocalDate targetDate = LocalDate.parse(date);
            if (DayRules.isPast(targetDate, userTimeService.today(user))) {
                return "Cannot copy the routine into a past day (" + date + ") — that day has already passed.";
            }
            if (!dailyRoutineService.copyRoutineIfEmpty(user, targetDate, ActivityActor.BUDDY)) {
                return "Not done: " + date + " already has tasks.";
            }
            BuddyToolContext.record(toolContext, BuddyChange.day(targetDate, "Copied the routine into the plan for " + date));
            return "Copied the routine into the plan for " + date + ".";
        } catch (Exception e) {
            logger.warn("Buddy tool {} failed for user {}", "copyRoutineToDay", userId, e);
            return "Failed to copy the routine: " + e.getMessage();
        }
    }

    @Tool(description = "Update one or more tasks in the user's daily routine for a specific date. " +
            "Identify each task by its taskId. Can change name, time, duration, completed status, color (palette id) or category (exact name of one of the user's categories; empty keeps it).")
    public String updateDailyTasks(
            ToolContext toolContext,
            @ToolParam(description = "The date in yyyy-MM-dd format") String date,
            @ToolParam(description = "List of daily task updates") List<DailyTaskUpdateInput> updates) {
        UUID userId = BuddyToolContext.userIdOrNull(toolContext);
        if (userId == null) {
            return BuddyToolContext.NO_USER;
        }
        BuddyToolContext.countToolCall(toolContext);
        try {
            User user = userService.getUserById(userId);
            LocalDate targetDate = LocalDate.parse(date);
            boolean isPastDate = DayRules.isPast(targetDate, userTimeService.today(user));
            DailyRoutine routine = dailyRoutineRepository.findByUserAndDate(user, targetDate)
                    .orElseThrow(() -> new RuntimeException("Daily routine not found for date: " + date));

            List<DailyTask> toUpdate = new ArrayList<>();
            for (DailyTaskUpdateInput u : updates) {
                UUID taskId = UUID.fromString(u.taskId());
                DailyTask existing = dailyRoutineService.tasksOf(routine).stream()
                        .filter(t -> t.getId().equals(taskId))
                        .findFirst()
                        .orElseThrow(() -> new RuntimeException("Task id '" + u.taskId() + "' not found in daily routine for " + date));

                DailyTask details = new DailyTask();
                details.setId(existing.getId());
                details.setName(u.newName() != null ? u.newName() : existing.getName());
                details.setDescription(u.description() != null ? u.description() : existing.getDescription());
                // Past daily routines are frozen: never change the time schedule, only content/completion.
                details.setStartTime(!isPastDate && u.startTime() != null ? LocalTime.parse(u.startTime()) : existing.getStartTime());
                Integer requestedDuration = u.durationMinutes();
                details.setDurationMinutes(!isPastDate && requestedDuration != null ? requestedDuration : existing.getDurationMinutes());
                Boolean requestedCompleted = u.completed();
                details.setCompleted(requestedCompleted != null ? requestedCompleted : existing.getCompleted());
                details.setCategoryId(existing.getCategoryId());
                // Colour is content, not schedule, so past days may change it too.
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

            dailyRoutineService.updateDailyTasks(toUpdate, ActivityActor.BUDDY);
            BuddyToolContext.record(toolContext, BuddyChange.day(targetDate, "Changed "
                    + BuddyChange.quoted(toUpdate.stream().map(DailyTask::getName).toList()) + " in the plan for " + date));
            return "Successfully updated " + toUpdate.size() + " task(s) in daily routine for " + date + ".";
        } catch (Exception e) {
            logger.warn("Buddy tool {} failed for user {}", "updateDailyTasks", userId, e);
            return "Failed to update daily tasks: " + e.getMessage();
        }
    }

    @Tool(description = "Delete one or more tasks from the user's daily routine for a specific date by their task IDs.")
    public String deleteDailyTasks(
            ToolContext toolContext,
            @ToolParam(description = "The date in yyyy-MM-dd format") String date,
            @ToolParam(description = "List of task IDs to delete") List<String> taskIds) {
        UUID userId = BuddyToolContext.userIdOrNull(toolContext);
        if (userId == null) {
            return BuddyToolContext.NO_USER;
        }
        BuddyToolContext.countToolCall(toolContext);
        try {
            User user = userService.getUserById(userId);
            LocalDate targetDate = LocalDate.parse(date);
            DailyRoutine routine = dailyRoutineRepository.findByUserAndDate(user, targetDate)
                    .orElseThrow(() -> new RuntimeException("Daily routine not found for date: " + date));

            List<UUID> requestedIds = taskIds.stream()
                    .map(UUID::fromString)
                    .collect(Collectors.toList());

            List<DailyTask> matching = dailyRoutineService.tasksOf(routine).stream()
                    .filter(t -> requestedIds.contains(t.getId()))
                    .toList();
            List<UUID> ids = matching.stream().map(DailyTask::getId).collect(Collectors.toList());

            if (ids.isEmpty()) return "No matching tasks found to delete.";

            String names = BuddyChange.quoted(matching.stream().map(DailyTask::getName).toList());
            dailyRoutineService.deleteDailyTasks(ids, ActivityActor.BUDDY);
            BuddyToolContext.record(toolContext, BuddyChange.day(targetDate, "Removed " + names + " from the plan for " + date));
            return "Successfully deleted " + ids.size() + " task(s) from daily routine for " + date + ".";
        } catch (Exception e) {
            logger.warn("Buddy tool {} failed for user {}", "deleteDailyTasks", userId, e);
            return "Failed to delete daily tasks: " + e.getMessage();
        }
    }

    private static boolean hasCategory(String name) {
        return name != null && !name.isBlank();
    }
}
