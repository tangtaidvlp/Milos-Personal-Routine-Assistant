package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.funcs.TodoRules;
import com.tom.payment.routinemanager.model.Todo;
import com.tom.payment.routinemanager.repository.TodoRepository;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/** Flow: a to-do is put on the timeline and stays linked to its block (F030, contracts/todos-api.md). */
class TodoScheduleComponentTest extends BaseComponentTest {

    private static final String DAILY = "/api/routine-manager/daily-routine";

    @Autowired
    private TodoRepository todoRepository;

    @Test
    void schedulingAddsALinkedBlockAndSchedulingAgainMovesIt() throws Exception {
        TestUser user = newUser("schedule");
        LocalDate today = clock.today();
        LocalDate later = today.plusDays(2);
        String id = createTodo(user, "Report");

        JsonNode scheduled = read(schedule(user, id, today, "14:00").andExpect(status().isOk()));
        assertEquals(today.toString(), scheduled.at("/scheduled/date").asText());
        assertEquals("14:00", scheduled.at("/scheduled/startTime").asText());
        assertEquals(30, scheduled.at("/scheduled/durationMinutes").asInt());
        JsonNode block = block(user, today, "Report");
        assertEquals(id, block.get("todoId").asText());
        assertFalse(block.get("completed").asBoolean());
        assertTrue(block.get("completed").isBoolean());
        assertEquals(scheduled.at("/scheduled/taskId").asText(), block.get("id").asText());

        mvc.perform(as(user, post(DAILY + "/" + user.id()).param("date", later.toString()))).andExpect(status().isOk());
        schedule(user, id, later, "09:00").andExpect(status().isOk());
        assertEquals(0, openDay(user, today).get("tasks").size());
        assertEquals(id, block(user, later, "Report").get("todoId").asText());
        assertEquals(later.toString(), todo(user, id).at("/scheduled/date").asText());

        mvc.perform(as(user, delete(todoUrl(user, id) + "/schedule"))).andExpect(status().isOk());
        assertTrue(todo(user, id).get("scheduled").isNull());
        assertEquals(0, openDay(user, later).get("tasks").size());
        mvc.perform(as(user, delete(todoUrl(user, id) + "/schedule"))).andExpect(status().isOk());
    }

    @Test
    void schedulingIsRefusedAndTheToDoStaysWhereItWas() throws Exception {
        TestUser user = newUser("schedule");
        LocalDate today = clock.today();
        String id = createTodo(user, "Report");
        schedule(user, id, today, "14:00").andExpect(status().isOk());
        addTasks(user, today, task("A", "09:00"), task("B", "09:00"), task("C", "09:00"));

        assertEquals(TodoRules.PAST_DAY, refusal(schedule(user, id, today.minusDays(1), "09:00"), HttpStatus.BAD_REQUEST));
        assertEquals(TodoRules.PLAN_DAY_FIRST, refusal(schedule(user, id, today.plusDays(3), "09:00"), HttpStatus.CONFLICT));
        assertEquals("A time slot can hold at most 3 tasks.",
                refusal(schedule(user, id, today, "09:00"), HttpStatus.CONFLICT));
        mvc.perform(as(user, put(todoUrl(user, id) + "/schedule"), Map.of("startTime", "09:00")))
                .andExpect(error(HttpStatus.BAD_REQUEST));
        mvc.perform(as(user, put(todoUrl(user, id) + "/schedule"), Map.of("date", today.toString())))
                .andExpect(error(HttpStatus.BAD_REQUEST));
        assertEquals("14:00", todo(user, id).at("/scheduled/startTime").asText());

        setDone(user, id, true).andExpect(status().isOk());
        assertEquals(TodoRules.REOPEN_FIRST, refusal(schedule(user, id, today, "16:00"), HttpStatus.CONFLICT));
    }

    @Test
    void aPastBlockStaysAsNotDoneWhenTheToDoIsScheduledAgainOrUnscheduled() throws Exception {
        TestUser user = newUser("schedule");
        LocalDate first = clock.today();
        String id = createTodo(user, "Report");
        schedule(user, id, first, "14:00").andExpect(status().isOk());
        clock.setToday(first.plusDays(1));

        // The passed, unticked block never counts as done.
        JsonNode outcomes = read(mvc.perform(as(user, get("/api/v1/users/" + user.id() + "/activity/days")
                .param("from", first.toString()).param("to", first.toString()))).andExpect(status().isOk()));
        assertEquals("Report", outcomes.at("/days/0/dropped/0/name").asText());
        assertFalse(todo(user, id).get("done").asBoolean());

        schedule(user, id, first.plusDays(1), "10:00").andExpect(status().isOk());
        JsonNode old = block(user, first, "Report");
        assertTrue(old.get("todoId").isNull());
        assertFalse(old.get("completed").asBoolean());

        clock.setToday(first.plusDays(2));
        mvc.perform(as(user, delete(todoUrl(user, id) + "/schedule"))).andExpect(status().isOk());
        assertTrue(todo(user, id).get("scheduled").isNull());
        assertTrue(block(user, first.plusDays(1), "Report").get("todoId").isNull());
    }

    @Test
    void doneStateFollowsFromEitherSide() throws Exception {
        TestUser user = newUser("schedule");
        LocalDate today = clock.today();
        String id = createTodo(user, "Report");
        schedule(user, id, today, "14:00").andExpect(status().isOk());
        JsonNode block = block(user, today, "Report");

        updateBlock(user, block, true).andExpect(status().isOk());
        assertTrue(todo(user, id).get("done").asBoolean());
        updateBlock(user, block, null).andExpect(status().isOk());
        assertFalse(todo(user, id).get("done").asBoolean());
        assertFalse(block(user, today, "Report").get("completed").asBoolean());
        assertTrue(block(user, today, "Report").get("completed").isBoolean());

        setDone(user, id, true).andExpect(status().isOk());
        assertTrue(block(user, today, "Report").get("completed").asBoolean());
        setDone(user, id, false).andExpect(status().isOk());
        assertFalse(block(user, today, "Report").get("completed").asBoolean());

        Map<String, Object> ticked = change(block);
        ticked.put("completed", true);
        changes(user, today, Map.of("update", List.of(ticked))).andExpect(status().isOk());
        assertTrue(todo(user, id).get("done").asBoolean());
    }

    @Test
    void tickingABlockReopensNothingPastTheCap() throws Exception {
        TestUser user = newUser("schedule");
        LocalDate today = clock.today();
        String id = createTodo(user, "Report");
        schedule(user, id, today, "14:00").andExpect(status().isOk());
        setDone(user, id, true).andExpect(status().isOk());
        List<Todo> open = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            Todo todo = new Todo();
            todo.setUserId(user.id());
            todo.setTitle("Seeded " + i);
            todo.setCreatedAt(OffsetDateTime.now(clock));
            open.add(todo);
        }
        todoRepository.saveAll(open);

        updateBlock(user, block(user, today, "Report"), false).andExpect(error(HttpStatus.CONFLICT));

        assertTrue(block(user, today, "Report").get("completed").asBoolean());
        assertTrue(todo(user, id).get("done").asBoolean());
    }

    @Test
    void removingTheBlockUnschedulesAndUndoLinksItAgain() throws Exception {
        TestUser user = newUser("schedule");
        LocalDate today = clock.today();
        String id = createTodo(user, "Report");
        schedule(user, id, today, "14:00").andExpect(status().isOk());

        JsonNode block = block(user, today, "Report");
        mvc.perform(as(user, delete(DAILY + "/tasks").param("taskIds", block.get("id").asText())))
                .andExpect(status().isNoContent());
        assertTrue(todo(user, id).get("scheduled").isNull());

        // Undo: the block returns with the to-do's current done state.
        setDone(user, id, true).andExpect(status().isOk());
        Map<String, Object> restored = change(block);
        restored.remove("id");
        JsonNode created = read(changes(user, today, Map.of("create", List.of(restored))).andExpect(status().isOk()));
        String restoredId = created.at("/createdIds/0").asText();
        assertEquals(restoredId, todo(user, id).at("/scheduled/taskId").asText());
        assertTrue(block(user, today, "Report").get("completed").asBoolean());

        // Redo in one request with another create: the freed link moves to the new block.
        JsonNode moved = read(changes(user, today, Map.of("delete", List.of(restoredId), "create", List.of(restored)))
                .andExpect(status().isOk()));
        assertNotEquals(restoredId, moved.at("/createdIds/0").asText());
        assertEquals(moved.at("/createdIds/0").asText(), todo(user, id).at("/scheduled/taskId").asText());

        mvc.perform(as(user, post(DAILY + "/" + user.id() + "/" + today + "/reset"))).andExpect(status().isNoContent());
        assertTrue(todo(user, id).get("scheduled").isNull());
    }

    @Test
    void aStaleOrForeignLinkBecomesAnOrdinaryTask() throws Exception {
        TestUser user = newUser("schedule");
        TestUser other = newUser("schedule");
        LocalDate today = clock.today();
        String mine = createTodo(user, "Mine");
        String twice = createTodo(user, "Twice");
        String theirs = createTodo(other, "Theirs");
        schedule(user, mine, today, "14:00").andExpect(status().isOk());

        changes(user, today, Map.of("create", List.of(link("Stale", "08:00", mine), link("Foreign", "10:00", theirs),
                        link("First", "11:00", twice), link("Second", "12:00", twice))))
                .andExpect(status().isOk());

        assertTrue(block(user, today, "Stale").get("todoId").isNull());
        assertTrue(block(user, today, "Stale").get("completed").isNull());
        assertTrue(block(user, today, "Foreign").get("todoId").isNull());
        assertEquals(twice, block(user, today, "First").get("todoId").asText());
        assertTrue(block(user, today, "Second").get("todoId").isNull());
        assertTrue(todo(other, theirs).get("scheduled").isNull());
    }

    @Test
    void todoIdSentToAddOrUpdateIsIgnored() throws Exception {
        TestUser user = newUser("schedule");
        LocalDate today = clock.today();
        String id = createTodo(user, "Report");

        addTasks(user, today, link("Added", "08:00", id));
        JsonNode added = block(user, today, "Added");
        assertTrue(added.get("todoId").isNull());

        Map<String, Object> update = change(added);
        update.put("todoId", id);
        mvc.perform(as(user, put(DAILY + "/tasks"), List.of(update))).andExpect(status().isOk());
        assertTrue(block(user, today, "Added").get("todoId").isNull());
        assertTrue(todo(user, id).get("scheduled").isNull());
    }

    @Test
    void deletingAScheduledToDoKeepsItsBlockAndDoneState() throws Exception {
        TestUser user = newUser("schedule");
        LocalDate today = clock.today();
        String id = createTodo(user, "Report");
        schedule(user, id, today, "14:00").andExpect(status().isOk());
        setDone(user, id, true).andExpect(status().isOk());

        mvc.perform(as(user, delete(todoUrl(user, id)))).andExpect(status().isNoContent());

        JsonNode block = block(user, today, "Report");
        assertTrue(block.get("todoId").isNull());
        assertTrue(block.get("completed").asBoolean());
    }

    private String createTodo(TestUser user, String title) throws Exception {
        return read(mvc.perform(as(user, post(todosUrl(user)), Map.of("title", title)))
                .andExpect(status().isCreated())).get("id").asText();
    }

    private JsonNode todo(TestUser user, String id) throws Exception {
        return read(mvc.perform(as(user, get(todoUrl(user, id)))).andExpect(status().isOk()));
    }

    private ResultActions schedule(TestUser user, String id, LocalDate date, String startTime) throws Exception {
        return mvc.perform(as(user, put(todoUrl(user, id) + "/schedule"),
                Map.of("date", date.toString(), "startTime", startTime)));
    }

    private ResultActions setDone(TestUser user, String id, boolean done) throws Exception {
        return mvc.perform(as(user, put(todoUrl(user, id) + "/done"), Map.of("done", done)));
    }

    private String refusal(ResultActions result, HttpStatus expected) throws Exception {
        return read(result.andExpect(error(expected))).get("message").asText();
    }

    private JsonNode block(TestUser user, LocalDate date, String name) throws Exception {
        for (JsonNode task : openDay(user, date).get("tasks")) {
            if (name.equals(task.get("name").asText())) {
                return task;
            }
        }
        throw new AssertionError("no task " + name + " on " + date);
    }

    @SafeVarargs
    private void addTasks(TestUser user, LocalDate date, Map<String, Object>... tasks) throws Exception {
        String routineId = openDay(user, date).get("id").asText();
        mvc.perform(as(user, post(DAILY + "/" + routineId + "/tasks"), List.of(tasks))).andExpect(status().isOk());
    }

    private ResultActions updateBlock(TestUser user, JsonNode block, Boolean completed) throws Exception {
        Map<String, Object> update = change(block);
        update.put("completed", completed);
        return mvc.perform(as(user, put(DAILY + "/tasks"), List.of(update)));
    }

    private ResultActions changes(TestUser user, LocalDate date, Map<String, Object> request) throws Exception {
        return mvc.perform(as(user, post(DAILY + "/" + user.id() + "/" + date + "/task-changes"), request));
    }

    private static Map<String, Object> change(JsonNode block) {
        Map<String, Object> change = task(block.get("name").asText(), block.get("startTime").asText());
        change.put("id", block.get("id").asText());
        if (!block.get("todoId").isNull()) {
            change.put("todoId", block.get("todoId").asText());
        }
        return change;
    }

    private static Map<String, Object> link(String name, String startTime, String todoId) {
        Map<String, Object> task = task(name, startTime);
        task.put("todoId", todoId);
        return task;
    }

    private static Map<String, Object> task(String name, String startTime) {
        return new HashMap<>(Map.of("name", name, "startTime", startTime, "durationMinutes", 30));
    }

    private static String todosUrl(TestUser user) {
        return "/api/v1/users/" + user.id() + "/todos";
    }

    private static String todoUrl(TestUser user, String id) {
        return todosUrl(user) + "/" + id;
    }
}
