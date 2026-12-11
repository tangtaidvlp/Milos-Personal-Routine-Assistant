package com.tom.payment.routinemanager.component;

import org.springframework.ai.chat.model.ToolContext;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.ActivityKind;
import com.tom.payment.routinemanager.model.ActivityRecord;
import com.tom.payment.routinemanager.repository.ActivityRecordRepository;
import com.tom.payment.routinemanager.service.aitools.DailyRoutineAiTools;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Flow: every plan change is recorded with its actor, in the same transaction as the change (F020).
 * What each kind of change produces is in unit/ActivityChangeRulesTest.
 */
class ActivityHistoryComponentTest extends BaseComponentTest {

    private static final String DAILY = "/api/routine-manager/daily-routine";

    @Autowired private ActivityRecordRepository records;
    @Autowired private DailyRoutineAiTools dailyTools;
    @Autowired private TransactionTemplate tx;

    @Test
    void theUsersOwnChangesAreRecordedOneByOne() throws Exception {
        TestUser user = newUser("history");
        LocalDate day = clock.today().plusDays(1);
        String routineId = ensureDay(user, day).get("id").asText();

        String taskId = add(user, routineId, task("Run", "08:00", 30)).get(0).get("id").asText();
        ActivityRecord added = only(user, ActivityKind.ADDED);
        assertEquals(user.id(), added.getUserId());
        assertEquals(day, added.getDay());
        assertEquals(ActivityActor.USER, added.getActor());
        assertEquals(UUID.fromString(taskId), added.getTaskId());
        assertEquals("Run", added.getTaskName());
        assertEquals(clock.instant(), added.getOccurredAt());

        update(user, taskId, "Run", "08:00", 30, true);
        update(user, taskId, "Run", "08:00", 30, false);
        assertEquals(ActivityActor.USER, only(user, ActivityKind.DONE).getActor());
        assertEquals(ActivityActor.USER, only(user, ActivityKind.NOT_DONE).getActor());

        update(user, taskId, "Run", "09:00", 30, false);
        assertEquals("start 08:00→09:00", only(user, ActivityKind.CHANGED).getDetail());

        update(user, taskId, "Run", "09:00", 30, false);
        assertEquals(4, records(user).size());

        mvc.perform(as(user, delete(DAILY + "/tasks").param("taskIds", taskId))).andExpect(status().isNoContent());
        ActivityRecord removed = only(user, ActivityKind.REMOVED);
        assertEquals(day, removed.getDay());
        assertEquals("Run", removed.getTaskName());
    }

    @Test
    void anUndoStepRecordsEachDeleteUpdateAndCreate() throws Exception {
        TestUser user = newUser("history");
        LocalDate day = clock.today().plusDays(1);
        String routineId = ensureDay(user, day).get("id").asText();
        JsonNode seeded = add(user, routineId, task("A", "09:00", 30), task("B", "11:00", 30));
        Map<String, Object> rename = task("A2", "09:00", 30);
        rename.put("id", seeded.get(0).get("id").asText());

        mvc.perform(as(user, post(DAILY + "/" + user.id() + "/" + day + "/task-changes"), Map.of(
                        "delete", List.of(seeded.get(1).get("id").asText()),
                        "update", List.of(rename),
                        "create", List.of(task("C", "13:00", 30)))))
                .andExpect(status().isOk());

        assertEquals("B", only(user, ActivityKind.REMOVED).getTaskName());
        assertEquals("name A→A2", only(user, ActivityKind.CHANGED).getDetail());
        assertEquals(3, records(user, ActivityKind.ADDED).size());
        assertTrue(records(user).stream().allMatch(r -> r.getActor() == ActivityActor.USER));
    }

    @Test
    void resettingADayIsOneRecordWithoutATask() throws Exception {
        TestUser user = newUser("history");
        LocalDate today = clock.today();
        ensureDay(user, today);

        mvc.perform(as(user, post(DAILY + "/" + user.id() + "/" + today + "/reset"))).andExpect(status().isNoContent());
        LocalDate tomorrow = today.plusDays(1);
        mvc.perform(as(user, post(DAILY + "/" + user.id() + "/" + tomorrow + "/reset"))).andExpect(status().isNoContent());

        List<ActivityRecord> resets = records(user, ActivityKind.DAY_RESET);
        assertEquals(List.of(today, tomorrow), resets.stream().map(ActivityRecord::getDay).sorted().toList());
        for (ActivityRecord reset : resets) {
            assertEquals(ActivityActor.USER, reset.getActor());
            assertNull(reset.getTaskId());
            assertNull(reset.getTaskName());
        }
    }

    @Test
    void aRefusedChangeLeavesNoRecord() throws Exception {
        TestUser user = newUser("history");
        String routineId = ensureDay(user, clock.today().plusDays(1)).get("id").asText();
        add(user, routineId, task("A", "09:00", 60), task("B", "09:00", 60), task("C", "09:00", 60));
        assertEquals(3, records(user).size());

        mvc.perform(as(user, post(DAILY + "/" + routineId + "/tasks"), List.of(task("D", "09:30", 15))))
                .andExpect(error(HttpStatus.CONFLICT));
        mvc.perform(as(user, post(DAILY + "/" + routineId + "/tasks"), List.of(task("E", "15:00", 0))))
                .andExpect(error(HttpStatus.BAD_REQUEST));

        assertEquals(3, records(user).size());
    }

    @Test
    void buddysChangesAreRecordedAsBuddy() throws Exception {
        TestUser user = newUser("history");
        LocalDate day = clock.today().plusDays(1);
        ensureDay(user, day);
        ToolContext uid = tools(user);

        String added = tx.execute(s -> dailyTools.addDailyTasks(uid, day.toString(), List.of(
                new DailyRoutineAiTools.DailyTaskInput("Nap", "", "14:00", 20, false, null, null),
                new DailyRoutineAiTools.DailyTaskInput("Read", "", "16:00", 30, false, null, null))));
        assertTrue(added.startsWith("Successfully"), added);
        assertEquals(2, records(user, ActivityKind.ADDED).size());
        assertTrue(records(user).stream().allMatch(r -> r.getActor() == ActivityActor.BUDDY && r.getDay().equals(day)));

        JsonNode tasks = read(mvc.perform(as(user, get(DAILY + "/" + user.id()).param("date", day.toString())))
                .andExpect(status().isOk())).get("tasks");
        String nap = tasks.get(0).get("id").asText();
        String read = tasks.get(1).get("id").asText();
        String updated = tx.execute(s -> dailyTools.updateDailyTasks(uid, day.toString(), List.of(
                new DailyRoutineAiTools.DailyTaskUpdateInput(nap, null, null, null, null, true, null, null))));
        assertTrue(updated.startsWith("Successfully"), updated);
        assertEquals(ActivityActor.BUDDY, only(user, ActivityKind.DONE).getActor());

        String deleted = tx.execute(s -> dailyTools.deleteDailyTasks(uid, day.toString(), List.of(read)));
        assertTrue(deleted.startsWith("Successfully"), deleted);
        assertEquals(ActivityActor.BUDDY, only(user, ActivityKind.REMOVED).getActor());
    }

    @Test
    void retentionDeletesOnlyRecordsOlderThanNinetyDays() throws Exception {
        TestUser user = newUser("history");
        UUID old = seed(user, Duration.ofDays(91));
        UUID recent = seed(user, Duration.ofDays(89));

        mvc.perform(as(user, post("/api/support/cron/activity-retention"))).andExpect(status().isOk());

        assertFalse(records.existsById(old));
        assertTrue(records.existsById(recent));
    }

    // ---------- helpers ----------

    private UUID seed(TestUser user, Duration age) {
        ActivityRecord record = new ActivityRecord();
        record.setUserId(user.id());
        record.setDay(clock.today());
        record.setKind(ActivityKind.ADDED);
        record.setActor(ActivityActor.USER);
        record.setOccurredAt(clock.instant().minus(age));
        return records.save(record).getId();
    }

    private List<ActivityRecord> records(TestUser user) {
        return records.findAll().stream().filter(r -> r.getUserId().equals(user.id())).toList();
    }

    private List<ActivityRecord> records(TestUser user, ActivityKind kind) {
        return records(user).stream().filter(r -> r.getKind() == kind).toList();
    }

    private ActivityRecord only(TestUser user, ActivityKind kind) {
        List<ActivityRecord> found = records(user, kind);
        assertEquals(1, found.size(), "records of kind " + kind);
        return found.get(0);
    }

    private JsonNode ensureDay(TestUser user, LocalDate date) throws Exception {
        return read(mvc.perform(as(user, post(DAILY + "/" + user.id()).param("date", date.toString())))
                .andExpect(status().isOk()));
    }

    @SafeVarargs
    private JsonNode add(TestUser user, String routineId, Map<String, Object>... tasks) throws Exception {
        return read(mvc.perform(as(user, post(DAILY + "/" + routineId + "/tasks"), List.of(tasks)))
                .andExpect(status().isOk()));
    }

    private void update(TestUser user, String id, String name, String start, int minutes, boolean completed)
            throws Exception {
        mvc.perform(as(user, put(DAILY + "/tasks"), List.of(Map.of("id", id, "name", name, "startTime", start,
                        "durationMinutes", minutes, "completed", completed))))
                .andExpect(status().isOk());
    }

    private static Map<String, Object> task(String name, String start, int minutes) {
        return new java.util.HashMap<>(Map.of("name", name, "startTime", start, "durationMinutes", minutes));
    }
}
