package com.tom.payment.routinemanager.service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.config.TodoProperties;
import com.tom.payment.routinemanager.dto.TodoDonePage;
import com.tom.payment.routinemanager.dto.TodoListView;
import com.tom.payment.routinemanager.dto.TodoRequest;
import com.tom.payment.routinemanager.dto.TodoView;
import com.tom.payment.routinemanager.funcs.TodoRules;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.DailyTask;
import com.tom.payment.routinemanager.model.Todo;
import com.tom.payment.routinemanager.repository.TodoRepository;

import lombok.RequiredArgsConstructor;

/** A user's to-do list (specs/F030-todo-list). Every lookup is scoped by the owner. */
@Service
@RequiredArgsConstructor
public class TodoService {

    public static final String NOT_FOUND = "To-do not found";
    public static final int DONE_PAGE_SIZE = 50;

    private final TodoRepository repository;
    private final TodoLinkService links;
    private final TaskCategoryService taskCategoryService;
    private final TodoProperties properties;
    private final Clock clock;

    @Transactional(readOnly = true)
    public TodoListView list(UUID userId) {
        return new TodoListView(views(repository.findByUserIdAndCompletedAtIsNullOrderByCreatedAtDescIdDesc(userId)),
                properties.maxOpen());
    }

    @Transactional(readOnly = true)
    public TodoDonePage done(UUID userId, int page) {
        Slice<Todo> slice = repository.findByUserIdAndCompletedAtIsNotNullOrderByCompletedAtDescIdDesc(userId,
                PageRequest.of(Math.clamp(page, 0, Integer.MAX_VALUE / DONE_PAGE_SIZE), DONE_PAGE_SIZE));
        return new TodoDonePage(views(slice.getContent()), slice.hasNext(),
                repository.countByUserIdAndCompletedAtIsNotNull(userId));
    }

    @Transactional(readOnly = true)
    public TodoView get(UUID userId, UUID todoId) {
        return view(requireOwned(userId, todoId));
    }

    @Transactional
    public TodoView create(UUID userId, TodoRequest request) {
        TodoRules.Content content = validated(userId, request);
        links.requireRoomForOpen(userId);
        Todo todo = new Todo();
        todo.setUserId(userId);
        todo.setCreatedAt(OffsetDateTime.now(clock));
        apply(todo, content);
        return view(repository.save(todo));
    }

    /** Replaces every field and all steps; done state and the linked block stay as they are. */
    @Transactional
    public TodoView replace(UUID userId, UUID todoId, TodoRequest request) {
        TodoRules.Content content = validated(userId, request);
        Todo todo = requireOwned(userId, todoId);
        apply(todo, content);
        return view(todo);
    }

    /** All or nothing. */
    @Transactional
    public List<TodoView> createAll(UUID userId, List<TodoRequest> requests) {
        return requests.stream().map(request -> create(userId, request)).toList();
    }

    /** A partial change: {@code change} gets the to-do as it is now and returns what it should be. */
    @Transactional
    public TodoView update(UUID userId, UUID todoId, UnaryOperator<TodoRequest> change) {
        return replace(userId, todoId, change.apply(requestOf(requireOwned(userId, todoId))));
    }

    /** All or nothing. */
    @Transactional
    public List<TodoView> setDoneAll(UUID userId, List<UUID> todoIds, boolean done, ActivityActor actor) {
        return todoIds.stream().distinct().map(id -> setDone(userId, id, done, actor)).toList();
    }

    @Transactional
    public TodoView setDone(UUID userId, UUID todoId, boolean done, ActivityActor actor) {
        Todo todo = requireOwned(userId, todoId);
        links.setDone(todo, done, actor);
        return view(todo);
    }

    @Transactional
    public void delete(UUID userId, UUID todoId) {
        Todo todo = requireOwned(userId, todoId);
        links.unlink(todoId);
        repository.delete(todo);
    }

    @Transactional(readOnly = true)
    public Todo requireOwned(UUID userId, UUID todoId) {
        return repository.findByIdAndUserId(todoId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public TodoView view(Todo todo) {
        return TodoView.of(todo, links.blockOf(todo.getId()).orElse(null));
    }

    private List<TodoView> views(List<Todo> todos) {
        Map<UUID, DailyTask> blocks = links.blocksOf(todos.stream().map(Todo::getId).toList());
        return todos.stream().map(todo -> TodoView.of(todo, blocks.get(todo.getId()))).toList();
    }

    private TodoRules.Content validated(UUID userId, TodoRequest request) {
        TodoRules.Content content = normalize(request);
        taskCategoryService.requireOwned(userId, Collections.singletonList(content.categoryId()));
        return content;
    }

    private static TodoRules.Content normalize(TodoRequest request) {
        try {
            return TodoRules.normalize(request);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    private static TodoRequest requestOf(Todo todo) {
        return new TodoRequest(todo.getTitle(), todo.getNotes(), todo.getDueDate(),
                todo.getPriority() == null ? null : todo.getPriority().name(), todo.getDurationMinutes(),
                todo.getCategoryId(),
                todo.getSteps().stream().map(step -> new TodoRequest.Step(step.text(), step.done())).toList());
    }

    private static void apply(Todo todo, TodoRules.Content content) {
        todo.setTitle(content.title());
        todo.setNotes(content.notes());
        todo.setDueDate(content.dueDate());
        todo.setPriority(content.priority());
        todo.setDurationMinutes(content.durationMinutes());
        todo.setCategoryId(content.categoryId());
        todo.getSteps().clear();
        todo.getSteps().addAll(content.steps());
    }
}
