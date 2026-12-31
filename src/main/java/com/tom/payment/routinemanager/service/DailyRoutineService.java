package com.tom.payment.routinemanager.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.config.AheadPlanningProperties;
import com.tom.payment.routinemanager.dto.RoutineTaskInput;
import com.tom.payment.routinemanager.dto.TaskChangesRequest;
import com.tom.payment.routinemanager.funcs.ActivityChangeRules.TaskSnapshot;
import com.tom.payment.routinemanager.funcs.DayRules;
import com.tom.payment.routinemanager.funcs.TaskChangeRules;
import com.tom.payment.routinemanager.funcs.TaskTimeFunctions;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.DailyRoutine;
import com.tom.payment.routinemanager.model.DailyTask;
import com.tom.payment.routinemanager.model.DefaultRoutine;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.DailyRoutineRepository;
import com.tom.payment.routinemanager.repository.DailyTaskRepository;
import com.tom.payment.routinemanager.repository.UserRepository;
import com.tom.payment.routinemanager.service.activity.ActivityRecorder;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class DailyRoutineService {

    private final UserService userService;
    private final UserRepository userRepository;
    private final DefaultRoutineService defaultRoutineService;
    private final DailyRoutineRepository dailyRoutineRepository;
    private final DailyTaskRepository dailyTaskRepository;
    private final TaskColorService taskColorService;
    private final TaskCategoryService taskCategoryService;
    private final UserTimeService userTimeService;
    private final ActivityRecorder activityRecorder;
    private final AheadPlanningProperties aheadPlanning;
    private final TodoLinkService todoLinks;

    // This one is for new user creation
    // When they create account after the cron job has already run for the day
    // we need to create a daily routine for them
    //
    // Only "today" auto-clones from the default routine here. Browsing to any
    // other date must not silently write data just from looking at it, so a
    // missing non-today date comes back as a transient (unsaved) empty
    // routine instead. Use ensureDailyRoutine to explicitly create one.
    @Transactional
    public DailyRoutine getOrCreateDailyRoutine(UUID userId, LocalDate date) {
        User user = userService.getUserById(userId);

        DailyRoutine routine = dailyRoutineRepository.findByUserAndDate(user, date)
                .orElseGet(() -> {
                    if (date.isEqual(userTimeService.today(user))) {
                        return createDailyRoutineFromDefault(user, date);
                    }
                    DailyRoutine transientRoutine = new DailyRoutine();
                    transientRoutine.setUser(user);
                    transientRoutine.setDate(date);
                    return transientRoutine;
                });
        return taskColorService.fillNextColor(routine);
    }

    // Explicit, intent-driven get-or-create for any date (e.g. the user adds
    // their first task to a date that hasn't been touched yet) — always
    // persists and clones from the default routine if missing, regardless of
    // date.
    @Transactional
    public DailyRoutine ensureDailyRoutine(UUID userId, LocalDate date) {
        User user = userService.getUserById(userId);

        return taskColorService.fillNextColor(dailyRoutineRepository.findByUserAndDate(user, date)
                .orElseGet(() -> createDailyRoutineFromDefault(user, date)));
    }

    private DailyRoutine createDailyRoutineFromDefault(User user, LocalDate date) {
        int days = aheadPlanning.days();
        if (DayRules.isBeyondPlanningLimit(date, userTimeService.today(user), days)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Days more than " + days + " days ahead can't be planned");
        }
        // B017: one create at a time per user; a day made by a parallel request is returned as is.
        userRepository.findLockedById(user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        Optional<DailyRoutine> existing = dailyRoutineRepository.findByUserAndDate(user, date);
        if (existing.isPresent()) {
            return existing.get();
        }
        log.info("Creating daily routine for user {} on date {}", user.getId(), date);
        // Weekend dates copy the weekend routine when it has tasks, otherwise the weekday one.
        DefaultRoutine defaultRoutine = defaultRoutineService.resolveTemplateFor(user, date);

        DailyRoutine dailyRoutine = new DailyRoutine();
        dailyRoutine.setUser(user);
        dailyRoutine.setDate(date);
        copyTemplateTasks(defaultRoutine, dailyRoutine);
        return dailyRoutineRepository.save(dailyRoutine);
    }

    // Reset day (specs/F012): replace every task of the day with a fresh copy of its template,
    // in one transaction. Today and future days only; the day's reflection is not touched.
    @Transactional
    public void resetToDefault(User user, LocalDate date) {
        resetToDefault(user, date, ActivityActor.USER);
    }

    @Transactional
    public void resetToDefault(User user, LocalDate date, ActivityActor actor) {
        if (DayRules.isPast(date, userTimeService.today(user))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Past days can't be reset");
        }
        DailyRoutine routine = dailyRoutineRepository.findByUserAndDate(user, date).orElse(null);
        if (routine == null) {
            createDailyRoutineFromDefault(user, date);
        } else {
            log.info("Resetting daily routine for user {} on date {}", user.getId(), date);
            routine.getTasks().clear();
            // Delete the old rows before the copies are inserted.
            dailyRoutineRepository.saveAndFlush(routine);
            copyTemplateTasks(defaultRoutineService.resolveTemplateFor(user, date), routine);
            dailyRoutineRepository.save(routine);
        }
        activityRecorder.dayReset(user, date, actor);
    }

    /** Copies the routine into the day only when the day has no tasks (F023); false when it has some. */
    @Transactional
    public boolean copyRoutineIfEmpty(User user, LocalDate date, ActivityActor actor) {
        DailyRoutine routine = dailyRoutineRepository.findByUserAndDate(user, date).orElse(null);
        if (routine != null && !routine.getTasks().isEmpty()) {
            return false;
        }
        resetToDefault(user, date, actor);
        return true;
    }

    // Copies the template's tasks into the day (not done) and continues its colour sequence (F005 FR-003).
    private void copyTemplateTasks(DefaultRoutine template, DailyRoutine target) {
        template.getTasks().forEach(source -> {
            DailyTask task = new DailyTask();
            task.setName(source.getName());
            task.setDescription(source.getDescription());
            task.setStartTime(source.getStartTime());
            task.setDurationMinutes(source.getDurationMinutes());
            task.setCompleted(null);
            task.setColor(source.getColor());
            task.setOverlay(source.getOverlay());
            task.setCategoryId(source.getCategoryId());
            task.setRoutineItemId(source.getId());
            task.setDailyRoutine(target);
            target.getTasks().add(task);
        });
        target.setColorCursor(template.getColorCursor());
    }
    /** A day's tasks read without the lazy list, so Buddy's tools need no open session (bug-0005). */
    @Transactional(readOnly = true)
    public List<DailyTask> tasksOf(DailyRoutine routine) {
        return dailyTaskRepository.findByDailyRoutine(routine);
    }

    @Transactional
    public List<DailyTask> addDailyTasks(UUID dailyRoutineId, List<DailyTask> tasks, ActivityActor actor) {
        DailyRoutine routine = dailyRoutineRepository.findById(dailyRoutineId)
                .orElseThrow(() -> new RuntimeException("Daily routine not found"));
        // An id from the request body would make JPA merge into (overwrite) that existing row (B021).
        tasks.forEach(task -> task.setId(null));
        tasks.forEach(task -> TaskTimeFunctions.requireValidDuration(task.getDurationMinutes()));
        taskCategoryService.requireOwned(routine.getUser().getId(), tasks.stream().map(DailyTask::getCategoryId).toList());
        routine.setColorCursor(taskColorService.assign(routine.getColorCursor(), tasks,
                DailyTask::getName, DailyTask::getColor, DailyTask::setColor));

        List<DailyTask> savedTasks = tasks.stream().map(task -> {
            task.setDailyRoutine(routine);
            routine.getTasks().add(task);
            return task;
        }).collect(Collectors.toList());
        TaskTimeFunctions.requireOverlapCap(routine.getTasks(), savedTasks,
                DailyTask::getStartTime, DailyTask::getDurationMinutes);

        List<DailyTask> saved = dailyTaskRepository.saveAll(savedTasks);
        activityRecorder.added(saved, actor);
        return saved;
    }

    @Transactional
    public List<DailyTask> updateDailyTasks(List<DailyTask> tasksDetails, ActivityActor actor) {
        tasksDetails.forEach(details -> TaskTimeFunctions.requireValidDuration(details.getDurationMinutes()));
        Map<DailyRoutine, List<DailyTask>> changedByRoutine = new LinkedHashMap<>();
        Map<DailyTask, TaskSnapshot> before = new LinkedHashMap<>();
        List<DailyTask> updated = tasksDetails.stream().map(details -> {
            DailyTask existing = dailyTaskRepository.findById(details.getId())
                    .orElseThrow(() -> new RuntimeException("Daily task not found: " + details.getId()));
            before.put(existing, TaskSnapshot.of(existing));
            boolean timeChanged = !Objects.equals(existing.getStartTime(), details.getStartTime())
                    || existing.getDurationMinutes() != details.getDurationMinutes();
            existing.setName(details.getName());
            existing.setDescription(details.getDescription());
            existing.setStartTime(details.getStartTime());
            existing.setDurationMinutes(details.getDurationMinutes());
            existing.setCompleted(details.getCompleted());
            todoLinks.followBlock(existing);
            // A colour is only changed when one is sent; null keeps it (specs/F005 R4).
            if (details.getColor() != null) {
                taskColorService.requireValid(details.getColor());
                existing.setColor(details.getColor());
            }
            if (details.getOverlay() != null) {
                existing.setOverlay(details.getOverlay());
            }
            // Always replaced (null = uncategorised): the task dialog saves through here; Buddy copies the stored one.
            taskCategoryService.requireOwned(existing.getDailyRoutine().getUser().getId(), Collections.singletonList(details.getCategoryId()));
            existing.setCategoryId(details.getCategoryId());
            if (timeChanged && existing.getDailyRoutine() != null) {
                changedByRoutine.computeIfAbsent(existing.getDailyRoutine(), r -> new ArrayList<>()).add(existing);
            }
            return existing;
        }).collect(Collectors.toList());

        changedByRoutine.forEach((routine, changed) -> TaskTimeFunctions.requireOverlapCap(routine.getTasks(),
                changed, DailyTask::getStartTime, DailyTask::getDurationMinutes));
        before.forEach((task, snapshot) -> activityRecorder.changed(snapshot, task, actor));
        return dailyTaskRepository.saveAll(updated);
    }

    @Transactional
    public void deleteDailyTasks(List<UUID> taskIds, ActivityActor actor) {
        List<DailyTask> tasks = dailyTaskRepository.findAllById(taskIds);
        tasks.forEach(task -> {
            if (task.getDailyRoutine() != null) {
                task.getDailyRoutine().getTasks().remove(task);
            }
        });
        activityRecorder.removed(tasks, actor);
        dailyTaskRepository.deleteAll(tasks);
    }

    /**
     * Apply task changes (specs/F018): delete, update, then create, all or nothing. Created tasks are stored as sent
     * (no colour assignment, colour cursor untouched). Returns the created ids in request order.
     */
    @Transactional
    public List<UUID> applyTaskChanges(User user, LocalDate date, TaskChangesRequest request) {
        DailyRoutine routine = dailyRoutineRepository.findByUserAndDate(user, date)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Daily routine not found"));
        Map<UUID, DailyTask> tasksById = routine.getTasks().stream()
                .collect(Collectors.toMap(DailyTask::getId, Function.identity()));
        TaskChangeRules.requireValid(request, tasksById.keySet());
        Stream.concat(request.create().stream(), request.update().stream())
                .map(RoutineTaskInput::color).filter(Objects::nonNull).forEach(taskColorService::requireValid);
        taskCategoryService.requireOwned(user.getId(), Stream.concat(request.create().stream(), request.update().stream())
                .map(RoutineTaskInput::categoryId).toList());

        List<DailyTask> deleted = request.delete().stream().map(tasksById::get).toList();
        routine.getTasks().removeAll(deleted);
        activityRecorder.removed(deleted, ActivityActor.USER);
        dailyTaskRepository.deleteAll(deleted);
        // Deletes must reach the database first: a created task may take over a deleted one's unique todo_id.
        dailyTaskRepository.flush();

        List<DailyTask> changed = new ArrayList<>();
        for (RoutineTaskInput input : request.update()) {
            DailyTask task = tasksById.get(input.id());
            TaskSnapshot before = TaskSnapshot.of(task);
            if (applyUpdate(task, input)) {
                changed.add(task);
            }
            todoLinks.followBlock(task);
            activityRecorder.changed(before, task, ActivityActor.USER);
        }
        Set<UUID> relinked = new HashSet<>();
        List<DailyTask> created = request.create().stream().map(input -> {
            DailyTask task = newTask(routine, input);
            relink(task, input.todoId(), user.getId(), relinked);
            return task;
        }).toList();
        routine.getTasks().addAll(created);

        changed.addAll(created);
        TaskTimeFunctions.requireOverlapCap(routine.getTasks(), changed,
                DailyTask::getStartTime, DailyTask::getDurationMinutes);
        List<DailyTask> savedCreated = dailyTaskRepository.saveAll(created);
        activityRecorder.added(savedCreated, ActivityActor.USER);
        return savedCreated.stream().map(DailyTask::getId).toList();
    }

    /** Replaces the fields of an update (category too); colour, overlay and completed keep their value when null. Returns whether the time changed. */
    private static boolean applyUpdate(DailyTask task, RoutineTaskInput input) {
        boolean timeChanged = !Objects.equals(task.getStartTime(), input.startTime())
                || task.getDurationMinutes() != input.durationMinutes();
        task.setName(input.name());
        task.setDescription(input.description());
        task.setStartTime(input.startTime());
        task.setDurationMinutes(input.durationMinutes());
        if (input.color() != null) {
            task.setColor(input.color());
        }
        task.setCategoryId(input.categoryId());
        if (input.overlay() != null) {
            task.setOverlay(input.overlay());
        }
        if (input.completed() != null) {
            task.setCompleted(input.completed());
        }
        return timeChanged;
    }

    /** Undo restores a deleted block's to-do link; a stale or foreign id leaves an ordinary task. */
    private void relink(DailyTask task, UUID todoId, UUID userId, Set<UUID> relinked) {
        if (todoId == null || !relinked.add(todoId)) {
            return;
        }
        todoLinks.linkable(userId, todoId).ifPresent(todo -> {
            task.setTodoId(todoId);
            task.setCompleted(todo.isDone());
        });
    }

    private static DailyTask newTask(DailyRoutine routine, RoutineTaskInput input) {
        DailyTask task = new DailyTask();
        task.setName(input.name());
        task.setDescription(input.description());
        task.setStartTime(input.startTime());
        task.setDurationMinutes(input.durationMinutes());
        task.setCompleted(input.completed());
        task.setColor(input.color());
        task.setOverlay(input.overlay());
        task.setCategoryId(input.categoryId());
        task.setDailyRoutine(routine);
        return task;
    }

    // Called by the plan sweep with the user's local today. Weekday vs weekend is decided by
    // DefaultRoutineService.resolveTemplateFor (specs/.done.002-onboarding-instruction research R3).
    @Transactional
    public void spawnDailyRoutineForUser(User user, LocalDate today) {
        if (dailyRoutineRepository.findByUserAndDate(user, today).isPresent()) {
            log.info("Skip spawn for user {}: daily routine already exists for {}", user.getId(), today);
            return;
        }
        createDailyRoutineFromDefault(user, today);
    }
}
