package com.tom.payment.routinemanager.service.aitools;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import com.tom.payment.routinemanager.dto.ReflectionView;
import com.tom.payment.routinemanager.funcs.DayRules;
import com.tom.payment.routinemanager.funcs.JsonFunc;
import com.tom.payment.routinemanager.model.DefaultRoutine;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.DailyRoutineRepository;
import com.tom.payment.routinemanager.repository.DefaultRoutineRepository;
import com.tom.payment.routinemanager.service.UserService;
import com.tom.payment.routinemanager.service.UserTimeService;
import com.tom.payment.routinemanager.service.reflection.ReflectionService;

import lombok.RequiredArgsConstructor;

/**
 * Buddy's read-only tools (F022): the saved data of a day, a default routine or a reflection that
 * is not the page in view, so Buddy can use the task ids. They never create a row.
 */
@Service
@RequiredArgsConstructor
public class BuddyReadTools {

    private final UserService userService;
    private final UserTimeService userTimeService;
    private final DailyRoutineRepository dailyRoutineRepository;
    private final DefaultRoutineRepository defaultRoutineRepository;
    private final ReflectionService reflectionService;
    private final JsonFunc jsonFunc;

    private record TaskLine(String id, String name, String start, int durationMinutes, Boolean completed, String color) {
    }

    @Tool(description = "Read the user's saved plan for a date (task ids, names, times, completed). Use it before changing a day that is not the page in view.")
    public String getDayPlan(ToolContext toolContext, @ToolParam(description = "The date in yyyy-MM-dd format") String date) {
        if (!BuddyToolContext.allowToolCall(toolContext)) {
            return BuddyToolContext.TOO_MANY_STEPS;
        }
        UUID userId = BuddyToolContext.userIdOrNull(toolContext);
        if (userId == null) {
            return BuddyToolContext.NO_USER;
        }
        try {
            User user = userService.getUserById(userId);
            LocalDate day = LocalDate.parse(date);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("date", day.toString());
            result.put("isPast", DayRules.isPast(day, userTimeService.today(user)));
            var routine = dailyRoutineRepository.findByUserAndDate(user, day);
            if (routine.isEmpty()) {
                result.put("noPlan", true);
            } else {
                result.put("tasks", sorted(routine.get().getTasks().stream()
                        .map(t -> new TaskLine(t.getId().toString(), t.getName(), String.valueOf(t.getStartTime()),
                                t.getDurationMinutes(), t.isCompleted(), t.getColor())).toList()));
            }
            return jsonFunc.parseToJson(result);
        } catch (Exception e) {
            return "Not done: " + e.getMessage() + ".";
        }
    }

    @Tool(description = "Read a default routine (task ids, names, times). DAILY is the weekday routine, WEEKEND the weekend one. "
            + "Use it before changing a default routine that is not the page in view.")
    public String getDefaultRoutine(ToolContext toolContext, @ToolParam(description = "DAILY or WEEKEND") String type) {
        if (!BuddyToolContext.allowToolCall(toolContext)) {
            return BuddyToolContext.TOO_MANY_STEPS;
        }
        UUID userId = BuddyToolContext.userIdOrNull(toolContext);
        if (userId == null) {
            return BuddyToolContext.NO_USER;
        }
        try {
            User user = userService.getUserById(userId);
            DefaultRoutine.RoutineTypeEnum routineType = DefaultRoutine.RoutineTypeEnum.valueOf(type.trim().toUpperCase());
            Map<String, Object> result = new LinkedHashMap<>();
            var routine = defaultRoutineRepository.findByUserAndRoutineType(user, routineType);
            if (routine.isEmpty()) {
                result.put("type", routineType);
                result.put("missing", true);
            } else {
                result.put("id", routine.get().getId());
                result.put("type", routineType);
                result.put("tasks", sorted(routine.get().getTasks().stream()
                        .map(t -> new TaskLine(t.getId().toString(), t.getName(), String.valueOf(t.getStartTime()),
                                t.getDurationMinutes(), null, t.getColor())).toList()));
            }
            return jsonFunc.parseToJson(result);
        } catch (Exception e) {
            return "Not done: type must be DAILY or WEEKEND.";
        }
    }

    @Tool(description = "Read the user's reflection for a date (what really happened, and the plan it is compared with). "
            + "Use it before changing a reflection that is not the page in view.")
    public String getReflection(ToolContext toolContext, @ToolParam(description = "The date in yyyy-MM-dd format") String date) {
        if (!BuddyToolContext.allowToolCall(toolContext)) {
            return BuddyToolContext.TOO_MANY_STEPS;
        }
        UUID userId = BuddyToolContext.userIdOrNull(toolContext);
        if (userId == null) {
            return BuddyToolContext.NO_USER;
        }
        try {
            LocalDate day = LocalDate.parse(date);
            ReflectionView view = reflectionService.getView(userService.getUserById(userId), day);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("date", day.toString());
            result.put("exists", view.exists());
            if (view.exists()) {
                result.put("tasks", sorted(view.tasks().stream()
                        .map(t -> new TaskLine(t.getId().toString(), t.getName(), String.valueOf(t.getStartTime()),
                                t.getDurationMinutes(), null, t.getColor())).toList()));
                result.put("plannedTasks", view.plannedTasks());
            }
            return jsonFunc.parseToJson(result);
        } catch (Exception e) {
            return "Not done: " + e.getMessage() + ".";
        }
    }

    private static List<TaskLine> sorted(List<TaskLine> tasks) {
        return tasks.stream()
                .sorted(Comparator.comparing(TaskLine::start).thenComparing(TaskLine::name, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }
}
