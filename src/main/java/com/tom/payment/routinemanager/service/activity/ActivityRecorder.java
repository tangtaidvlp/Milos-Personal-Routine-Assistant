package com.tom.payment.routinemanager.service.activity;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.tom.payment.routinemanager.funcs.ActivityChangeRules;
import com.tom.payment.routinemanager.funcs.ActivityChangeRules.TaskSnapshot;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.ActivityKind;
import com.tom.payment.routinemanager.model.ActivityRecord;
import com.tom.payment.routinemanager.model.DailyRoutine;
import com.tom.payment.routinemanager.model.DailyTask;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.ActivityRecordRepository;

import lombok.RequiredArgsConstructor;

/**
 * Writes activity records inside the caller's transaction (specs/F020-activity-history), so a change
 * and its record are saved together or not at all. Owner and day come from the stored routine, never from input.
 */
@Service
@RequiredArgsConstructor
public class ActivityRecorder {

    private final ActivityRecordRepository repository;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public void added(List<DailyTask> tasks, ActivityActor actor) {
        repository.saveAll(tasks.stream().map(t -> record(t, ActivityKind.ADDED, actor, null)).toList());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void removed(List<DailyTask> tasks, ActivityActor actor) {
        repository.saveAll(tasks.stream().map(t -> record(t, ActivityKind.REMOVED, actor, null)).toList());
    }

    /** Records what changed between the snapshot taken before the update and the task now; nothing when nothing changed. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void changed(TaskSnapshot before, DailyTask after, ActivityActor actor) {
        List<ActivityRecord> records = new ArrayList<>();
        for (ActivityChangeRules.Change change : ActivityChangeRules.changes(before, TaskSnapshot.of(after))) {
            records.add(record(after, change.kind(), actor, change.detail()));
        }
        repository.saveAll(records);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void dayReset(User user, LocalDate day, ActivityActor actor) {
        ActivityRecord record = base(user.getId(), day, ActivityKind.DAY_RESET, actor);
        repository.save(record);
    }

    private ActivityRecord record(DailyTask task, ActivityKind kind, ActivityActor actor, String detail) {
        DailyRoutine routine = task.getDailyRoutine();
        ActivityRecord record = base(routine.getUser().getId(), routine.getDate(), kind, actor);
        record.setTaskId(task.getId());
        record.setTaskName(task.getName());
        record.setDetail(detail);
        return record;
    }

    private ActivityRecord base(UUID userId, LocalDate day, ActivityKind kind, ActivityActor actor) {
        ActivityRecord record = new ActivityRecord();
        record.setUserId(userId);
        record.setDay(day);
        record.setKind(kind);
        record.setActor(actor);
        record.setOccurredAt(clock.instant());
        return record;
    }
}
