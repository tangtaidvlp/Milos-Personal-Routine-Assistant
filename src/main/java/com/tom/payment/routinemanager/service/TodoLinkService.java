package com.tom.payment.routinemanager.service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.config.TodoProperties;
import com.tom.payment.routinemanager.funcs.ActivityChangeRules.TaskSnapshot;
import com.tom.payment.routinemanager.funcs.TodoRules;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.DailyTask;
import com.tom.payment.routinemanager.model.Todo;
import com.tom.payment.routinemanager.repository.DailyTaskRepository;
import com.tom.payment.routinemanager.repository.TodoRepository;
import com.tom.payment.routinemanager.repository.UserRepository;
import com.tom.payment.routinemanager.service.activity.ActivityRecorder;

import lombok.RequiredArgsConstructor;

/**
 * The link between a to-do and its timeline block (specs/F030-todo-list): their done state always matches,
 * whichever side changes it. Every write runs in the caller's transaction.
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class TodoLinkService {

    private final TodoRepository todoRepository;
    private final DailyTaskRepository dailyTaskRepository;
    private final UserRepository userRepository;
    private final TodoProperties properties;
    private final ActivityRecorder activityRecorder;
    private final Clock clock;

    /** The linked block of each scheduled to-do among these, by to-do id. */
    @Transactional(readOnly = true)
    public Map<UUID, DailyTask> blocksOf(Collection<UUID> todoIds) {
        if (todoIds.isEmpty()) {
            return Map.of();
        }
        return dailyTaskRepository.findByTodoIdIn(todoIds).stream()
                .collect(Collectors.toMap(DailyTask::getTodoId, Function.identity()));
    }

    @Transactional(readOnly = true)
    public Optional<DailyTask> blockOf(UUID todoId) {
        return Optional.ofNullable(blocksOf(List.of(todoId)).get(todoId));
    }

    /** 409 when one more open to-do would pass the cap. The user-row lock keeps two requests from both passing. */
    public void requireRoomForOpen(UUID userId) {
        lockUser(userId);
        if (todoRepository.countByUserIdAndCompletedAtIsNull(userId) >= properties.maxOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, TodoRules.limitReached(properties.maxOpen()));
        }
    }

    /** The to-do was ticked or unticked: its block follows. */
    public void setDone(Todo todo, boolean done, ActivityActor actor) {
        if (todo.isDone() == done) {
            return;
        }
        markTodo(todo, done);
        blockOf(todo.getId()).ifPresent(block -> {
            TaskSnapshot before = TaskSnapshot.of(block);
            block.setCompleted(done);
            activityRecorder.changed(before, block, actor);
        });
    }

    /**
     * The block's done state was written: the to-do follows. A linked block is never untouched (null),
     * or it would count as done once its time passed. Call before recording the block's change.
     */
    public void followBlock(DailyTask block) {
        if (block.getTodoId() == null) {
            return;
        }
        boolean done = Boolean.TRUE.equals(block.getCompleted());
        block.setCompleted(done);
        todoRepository.findById(block.getTodoId())
                .filter(todo -> todo.isDone() != done)
                .ifPresent(todo -> markTodo(todo, done));
    }

    /** The to-do, when it is the user's and no block has it (a task restored by undo may link to it again). */
    public Optional<Todo> linkable(UUID userId, UUID todoId) {
        lockUser(userId);
        return todoRepository.findByIdAndUserId(todoId, userId)
                .filter(todo -> blockOf(todoId).isEmpty());
    }

    /** The to-do is going away: its block stays as an ordinary task. */
    public void unlink(UUID todoId) {
        blockOf(todoId).ifPresent(block -> block.setTodoId(null));
    }

    private void markTodo(Todo todo, boolean done) {
        if (!done) {
            requireRoomForOpen(todo.getUserId());
        }
        todo.setCompletedAt(done ? OffsetDateTime.now(clock) : null);
    }

    private void lockUser(UUID userId) {
        userRepository.findLockedById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }
}
