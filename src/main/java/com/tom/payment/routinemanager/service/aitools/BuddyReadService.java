package com.tom.payment.routinemanager.service.aitools;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tom.payment.routinemanager.funcs.DayRules;
import com.tom.payment.routinemanager.funcs.JsonFunc;
import com.tom.payment.routinemanager.funcs.TaskDoneRules;
import com.tom.payment.routinemanager.model.DefaultRoutine;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.DailyRoutineRepository;
import com.tom.payment.routinemanager.repository.DefaultRoutineRepository;
import com.tom.payment.routinemanager.service.TaskCategoryService;
import com.tom.payment.routinemanager.service.UserService;
import com.tom.payment.routinemanager.service.UserTimeService;

import lombok.RequiredArgsConstructor;

/**
 * The reads behind {@link BuddyReadTools}, in a transaction of their own: a plan's or routine's tasks are
 * lazy, and a tool call runs outside any request transaction (open-in-view is off in prod). Never creates a row.
 */
@Service
@RequiredArgsConstructor
public class BuddyReadService {

    private final UserService userService;
    private final UserTimeService userTimeService;
    private final DailyRoutineRepository dailyRoutineRepository;
    private final DefaultRoutineRepository defaultRoutineRepository;
    private final JsonFunc jsonFunc;
    private final Clock clock;
    private final TaskCategoryService taskCategoryService;

    record TaskLine(String id, String name, String start, int durationMinutes, Boolean completed, String color, String category) {
    }

    @Transactional(readOnly = true)
    public String dayPlan(UUID userId, LocalDate day) {
        User user = userService.getUserById(userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("date", day.toString());
        LocalDate today = userTimeService.today(user);
        LocalTime now = LocalTime.now(clock.withZone(userTimeService.zone(user)));
        result.put("isPast", DayRules.isPast(day, today));
        var routine = dailyRoutineRepository.findByUserAndDate(user, day);
        if (routine.isEmpty()) {
            result.put("noPlan", true);
        } else {
            var names = taskCategoryService.namesById(userId);
            result.put("tasks", sorted(routine.get().getTasks().stream()
                    .map(t -> new TaskLine(t.getId().toString(), t.getName(), String.valueOf(t.getStartTime()),
                            t.getDurationMinutes(), TaskDoneRules.shownDone(t.getCompleted(), day, t.getStartTime(), t.getDurationMinutes(), today, now),
                            t.getColor(), names.get(t.getCategoryId()))).toList()));
        }
        return jsonFunc.parseToJson(result);
    }

    @Transactional(readOnly = true)
    public String dailyRoutine(UUID userId) {
        var routineType = DefaultRoutine.RoutineTypeEnum.DAILY;
        User user = userService.getUserById(userId);
        Map<String, Object> result = new LinkedHashMap<>();
        var routine = defaultRoutineRepository.findByUserAndRoutineType(user, routineType);
        if (routine.isEmpty()) {
            result.put("type", routineType);
            result.put("missing", true);
        } else {
            result.put("id", routine.get().getId());
            result.put("type", routineType);
            var names = taskCategoryService.namesById(userId);
            result.put("tasks", sorted(routine.get().getTasks().stream()
                    .map(t -> new TaskLine(t.getId().toString(), t.getName(), String.valueOf(t.getStartTime()),
                            t.getDurationMinutes(), null, t.getColor(), names.get(t.getCategoryId()))).toList()));
        }
        return jsonFunc.parseToJson(result);
    }

    static List<TaskLine> sorted(List<TaskLine> tasks) {
        return tasks.stream()
                .sorted(Comparator.comparing(TaskLine::start).thenComparing(TaskLine::name, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }
}
