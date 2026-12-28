package com.tom.payment.routinemanager.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.dto.TodoView;
import com.tom.payment.routinemanager.funcs.DayRules;
import com.tom.payment.routinemanager.funcs.TodoRules;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.DailyRoutine;
import com.tom.payment.routinemanager.model.DailyTask;
import com.tom.payment.routinemanager.model.Todo;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.DailyRoutineRepository;
import com.tom.payment.routinemanager.repository.DailyTaskRepository;
import com.tom.payment.routinemanager.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/** Puts a to-do on the timeline and takes it off again (specs/F030-todo-list, data-model "Rules"). */
@Service
@RequiredArgsConstructor
public class TodoScheduleService {

    private static final int DEFAULT_DURATION_MINUTES = 30;

    private final TodoService todoService;
    private final TodoLinkService links;
    private final DailyRoutineService dailyRoutineService;
    private final DailyRoutineRepository dailyRoutineRepository;
    private final DailyTaskRepository dailyTaskRepository;
    private final UserRepository userRepository;
    private final UserTimeService userTimeService;

    /** Scheduling again moves the link: a to-do has at most one block. */
    @Transactional
    public TodoView schedule(User user, UUID todoId, LocalDate date, LocalTime startTime, ActivityActor actor) {
        require(date != null, HttpStatus.BAD_REQUEST, "date is required.");
        require(startTime != null, HttpStatus.BAD_REQUEST, "startTime is required.");
        lockUser(user);
        Todo todo = todoService.requireOwned(user.getId(), todoId);
        require(!todo.isDone(), HttpStatus.CONFLICT, TodoRules.REOPEN_FIRST);
        LocalDate today = userTimeService.today(user);
        require(!DayRules.isPast(date, today), HttpStatus.BAD_REQUEST, TodoRules.PAST_DAY);

        UUID routineId = plannedDay(user, date, today).getId();
        removeBlock(todoId, today, actor);
        dailyRoutineService.addDailyTasks(routineId, List.of(blockFor(todo, startTime)), actor);
        return todoService.view(todo);
    }

    @Transactional
    public TodoView unschedule(User user, UUID todoId, ActivityActor actor) {
        lockUser(user);
        Todo todo = todoService.requireOwned(user.getId(), todoId);
        removeBlock(todoId, userTimeService.today(user), actor);
        return todoService.view(todo);
    }

    private DailyRoutine plannedDay(User user, LocalDate date, LocalDate today) {
        if (date.isEqual(today)) {
            return dailyRoutineService.ensureDailyRoutine(user.getId(), date);
        }
        return dailyRoutineRepository.findByUserAndDate(user, date)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, TodoRules.PLAN_DAY_FIRST));
    }

    /** A block of a past day is only unlinked, so that day's history stays. */
    private void removeBlock(UUID todoId, LocalDate today, ActivityActor actor) {
        links.blockOf(todoId).ifPresent(block -> {
            if (DayRules.isPast(block.getDailyRoutine().getDate(), today)) {
                block.setTodoId(null);
            } else {
                dailyRoutineService.deleteDailyTasks(List.of(block.getId()), actor);
            }
            // The unique todo_id must be free before a new block is inserted.
            dailyTaskRepository.flush();
        });
    }

    private static DailyTask blockFor(Todo todo, LocalTime startTime) {
        DailyTask block = new DailyTask();
        block.setTodoId(todo.getId());
        block.setName(todo.getTitle());
        block.setCategoryId(todo.getCategoryId());
        block.setStartTime(startTime);
        block.setDurationMinutes(todo.getDurationMinutes() == null ? DEFAULT_DURATION_MINUTES : todo.getDurationMinutes());
        block.setOverlay(false);
        block.setCompleted(false);
        return block;
    }

    private void lockUser(User user) {
        userRepository.findLockedById(user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private static void require(boolean isAllowed, HttpStatus refusal, String message) {
        if (!isAllowed) {
            throw new ResponseStatusException(refusal, message);
        }
    }
}
