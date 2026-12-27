package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.dto.RoutineTaskInput;
import com.tom.payment.routinemanager.dto.TaskChangesRequest;
import com.tom.payment.routinemanager.funcs.TaskChangeRules;

/** Rules: the input checks of "apply task changes" (F018). A 400 problem is reported before a 404 one. */
class TaskChangeRulesTest {

    private static final UUID KNOWN = UUID.randomUUID();
    private static final Set<UUID> ROUTINE_IDS = Set.of(KNOWN);

    @Test
    void nullListsCountAsEmpty() {
        assertDoesNotThrow(() -> check(new TaskChangesRequest(null, null, null)));
    }

    @Test
    void atMost500ChangesInTotal() {
        assertDoesNotThrow(() -> check(creates(500)));
        refused(HttpStatus.BAD_REQUEST, TaskChangeRules.TOO_MANY, creates(501));
    }

    @Test
    void nameIsRequiredAndAtMost255Characters() {
        refused(HttpStatus.BAD_REQUEST, TaskChangeRules.NAME_REQUIRED, create(input(null, "09:00", 30)));
        refused(HttpStatus.BAD_REQUEST, TaskChangeRules.NAME_REQUIRED, create(input("  ", "09:00", 30)));
        assertDoesNotThrow(() -> check(create(input("a".repeat(255), "09:00", 30))));
        refused(HttpStatus.BAD_REQUEST, TaskChangeRules.NAME_TOO_LONG, create(input("a".repeat(256), "09:00", 30)));
    }

    @Test
    void descriptionIsOptionalAndAtMost255Characters() {
        assertDoesNotThrow(() -> check(create(withDescription(null))));
        assertDoesNotThrow(() -> check(create(withDescription("d".repeat(255)))));
        refused(HttpStatus.BAD_REQUEST, TaskChangeRules.DESCRIPTION_TOO_LONG,
                create(withDescription("d".repeat(256))));
    }

    @Test
    void startTimeIsRequired() {
        refused(HttpStatus.BAD_REQUEST, TaskChangeRules.START_REQUIRED, create(input("Read", null, 30)));
    }

    @Test
    void durationIsRequiredAndBetween1And1440() {
        refused(HttpStatus.BAD_REQUEST, null, create(input("Read", "09:00", null)));
        refused(HttpStatus.BAD_REQUEST, null, create(input("Read", "09:00", 0)));
        refused(HttpStatus.BAD_REQUEST, null, create(input("Read", "09:00", 1441)));
        assertDoesNotThrow(() -> check(create(input("Read", "09:00", 1))));
        assertDoesNotThrow(() -> check(create(input("Read", "09:00", 1440))));
    }

    @Test
    void anUpdateNeedsAnId() {
        refused(HttpStatus.BAD_REQUEST, TaskChangeRules.UPDATE_ID_REQUIRED, update(input("Read", "09:00", 30)));
    }

    @Test
    void aDeletedIdCannotBeNull() {
        refused(HttpStatus.BAD_REQUEST, TaskChangeRules.DELETE_ID_REQUIRED,
                new TaskChangesRequest(null, null, Arrays.asList(KNOWN, null)));
    }

    @Test
    void aTaskIsChangedAtMostOncePerRequest() {
        RoutineTaskInput known = withId(KNOWN);
        refused(HttpStatus.BAD_REQUEST, TaskChangeRules.CHANGED_TWICE,
                new TaskChangesRequest(null, List.of(known), List.of(KNOWN)));
        refused(HttpStatus.BAD_REQUEST, TaskChangeRules.CHANGED_TWICE,
                new TaskChangesRequest(null, List.of(known, known), null));
        refused(HttpStatus.BAD_REQUEST, TaskChangeRules.CHANGED_TWICE,
                new TaskChangesRequest(null, null, List.of(KNOWN, KNOWN)));
    }

    @Test
    void anIdOutsideTheRoutineIsNotFound() {
        refused(HttpStatus.NOT_FOUND, TaskChangeRules.TASK_NOT_FOUND,
                new TaskChangesRequest(null, null, List.of(UUID.randomUUID())));
        refused(HttpStatus.NOT_FOUND, TaskChangeRules.TASK_NOT_FOUND,
                new TaskChangesRequest(null, List.of(withId(UUID.randomUUID())), null));
        assertDoesNotThrow(() -> check(new TaskChangesRequest(null, List.of(withId(KNOWN)), null)));
    }

    @Test
    void aBadRequestProblemWinsOverNotFound() {
        refused(HttpStatus.BAD_REQUEST, TaskChangeRules.NAME_REQUIRED, new TaskChangesRequest(
                List.of(input(null, "09:00", 30)), null, List.of(UUID.randomUUID())));
    }

    private static void check(TaskChangesRequest request) {
        TaskChangeRules.requireValid(request, ROUTINE_IDS);
    }

    private static void refused(HttpStatus status, String reason, TaskChangesRequest request) {
        ResponseStatusException refusal = assertThrows(ResponseStatusException.class, () -> check(request));
        assertEquals(status, refusal.getStatusCode());
        if (reason != null) {
            assertEquals(reason, refusal.getReason());
        }
    }

    private static TaskChangesRequest create(RoutineTaskInput task) {
        return new TaskChangesRequest(List.of(task), null, null);
    }

    private static TaskChangesRequest update(RoutineTaskInput task) {
        return new TaskChangesRequest(null, List.of(task), null);
    }

    private static TaskChangesRequest creates(int count) {
        List<RoutineTaskInput> tasks = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            tasks.add(input("Task", "09:00", 30));
        }
        return new TaskChangesRequest(tasks, null, null);
    }

    private static RoutineTaskInput input(String name, String start, Integer minutes) {
        return new RoutineTaskInput(null, name, null, start == null ? null : LocalTime.parse(start), minutes,
                null, null, null, null, null);
    }

    private static RoutineTaskInput withDescription(String description) {
        return new RoutineTaskInput(null, "Read", description, LocalTime.of(9, 0), 30, null, null, null, null, null);
    }

    private static RoutineTaskInput withId(UUID id) {
        return new RoutineTaskInput(id, "Read", null, LocalTime.of(9, 0), 30, null, null, null, null, null);
    }
}
