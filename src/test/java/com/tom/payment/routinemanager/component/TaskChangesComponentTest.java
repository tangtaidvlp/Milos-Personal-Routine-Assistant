package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Flow: one undo/redo step is applied to a routine, all or nothing (F018,
 * contracts/task-changes-api.md). Input rules are in unit/TaskChangeRulesTest.
 */
class TaskChangesComponentTest extends BaseComponentTest {

    private static final String DEFAULT = "/api/v1/default-routine";
    private static final String DAILY = "/api/routine-manager/daily-routine";

    @Test
    void dailyChangesAreAppliedTogether() throws Exception {
        TestUser user = newUser("changes");
        LocalDate today = clock.today();
        String routineId = day(user, today).get("id").asText();
        JsonNode seeded = addDailyTasks(user, routineId, List.of(task("A", "09:00", 30), task("B", "11:00", 30)));
        String a = seeded.get(0).get("id").asText();
        String b = seeded.get(1).get("id").asText();

        Map<String, Object> created = task("Gym", "07:00", 60);
        created.putAll(Map.of("description", "Legs", "color", "green", "overlay", true, "completed", true));
        Map<String, Object> moved = task("A", "10:00", 45);
        moved.put("id", a);

        JsonNode result = read(mvc.perform(as(user, post(dailyChanges(user, today)),
                        Map.of("create", List.of(created), "update", List.of(moved), "delete", List.of(b))))
                .andExpect(status().isOk()));
        assertEquals(1, result.get("createdIds").size());

        JsonNode tasks = day(user, today).get("tasks");
        assertEquals(2, tasks.size());
        assertEquals("10:00", byName(tasks, "A").get("startTime").asText());
        assertEquals(45, byName(tasks, "A").get("durationMinutes").asInt());
        JsonNode gym = byName(tasks, "Gym");
        assertEquals(result.get("createdIds").get(0).asText(), gym.get("id").asText());
        assertEquals("Legs", gym.get("description").asText());
        assertEquals("green", gym.get("color").asText());
        assertTrue(gym.get("overlay").asBoolean());
        assertTrue(gym.get("completed").asBoolean());
    }

    @Test
    void dailyUpdateKeepsColorOverlayAndCompletedWhenNotSent() throws Exception {
        TestUser user = newUser("changes");
        LocalDate today = clock.today();
        String routineId = day(user, today).get("id").asText();
        Map<String, Object> seed = task("A", "09:00", 30);
        seed.putAll(Map.of("color", "blue", "overlay", true, "completed", true));
        String a = addDailyTasks(user, routineId, List.of(seed)).get(0).get("id").asText();

        Map<String, Object> rename = task("A2", "09:00", 30);
        rename.put("id", a);
        mvc.perform(as(user, post(dailyChanges(user, today)), Map.of("update", List.of(rename))))
                .andExpect(status().isOk());

        JsonNode stored = byName(day(user, today).get("tasks"), "A2");
        assertEquals("blue", stored.get("color").asText());
        assertTrue(stored.get("overlay").asBoolean());
        assertTrue(stored.get("completed").asBoolean());
    }

    @Test
    void categoryIsSetByChangesAlwaysReplacedAndClearedByNull() throws Exception {
        TestUser user = newUser("changes");
        LocalDate today = clock.today();
        String routineId = day(user, today).get("id").asText();
        String a = addDailyTasks(user, routineId, List.of(task("A", "09:00", 30))).get(0).get("id").asText();
        String categoryId = firstCategoryId(user);

        Map<String, Object> categorised = task("A", "09:00", 30);
        categorised.putAll(Map.of("id", a, "categoryId", categoryId));
        mvc.perform(as(user, post(dailyChanges(user, today)), Map.of("update", List.of(categorised))))
                .andExpect(status().isOk());
        assertEquals(categoryId, byName(day(user, today).get("tasks"), "A").get("categoryId").asText());

        Map<String, Object> cleared = task("A", "09:00", 30);
        cleared.put("id", a);
        mvc.perform(as(user, post(dailyChanges(user, today)), Map.of("update", List.of(cleared))))
                .andExpect(status().isOk());
        assertTrue(byName(day(user, today).get("tasks"), "A").get("categoryId").isNull());
    }

    @Test
    void anotherUsersCategoryIsRefusedAndNothingChanges() throws Exception {
        TestUser user = newUser("changes");
        TestUser other = newUser("changes");
        LocalDate today = clock.today();
        day(user, today);
        Map<String, Object> created = task("Gym", "07:00", 60);
        created.put("categoryId", firstCategoryId(other));

        JsonNode refusal = read(mvc.perform(as(user, post(dailyChanges(user, today)), Map.of("create", List.of(created))))
                .andExpect(error(HttpStatus.BAD_REQUEST)));
        assertEquals("Unknown category", refusal.get("message").asText());
        assertEquals(0, day(user, today).get("tasks").size());

        String routineId = weekday(user).get("id").asText();
        mvc.perform(as(user, post(defaultChanges(user, "DAILY")), Map.of("create", List.of(created))))
                .andExpect(error(HttpStatus.BAD_REQUEST));
        assertEquals(0, weekday(user).get("tasks").size());
        assertEquals(routineId, weekday(user).get("id").asText());
    }

    @Test
    void defaultRoutineCategoryIsSetAndCopiedToTheWeekend() throws Exception {
        TestUser user = newUser("changes");
        String categoryId = firstCategoryId(user);
        Map<String, Object> created = task("Gym", "07:00", 60);
        created.put("categoryId", categoryId);
        mvc.perform(as(user, post(defaultChanges(user, "DAILY")), Map.of("create", List.of(created))))
                .andExpect(status().isOk());
        assertEquals(categoryId, byName(weekday(user).get("tasks"), "Gym").get("categoryId").asText());

        mvc.perform(as(user, post(DEFAULT + "/users/" + user.id() + "/copy-weekday-to-weekend")))
                .andExpect(status().isNoContent());
        assertEquals(categoryId, byName(weekend(user).get("tasks"), "Gym").get("categoryId").asText());
    }

    @Test
    void anEmptyRequestChangesNothing() throws Exception {
        TestUser user = newUser("changes");
        LocalDate today = clock.today();
        day(user, today);

        JsonNode result = read(mvc.perform(as(user, post(dailyChanges(user, today)), Map.of()))
                .andExpect(status().isOk()));
        assertEquals(0, result.get("createdIds").size());
    }

    @Test
    void aFourthTaskAtOnceRollsTheWholeRequestBack() throws Exception {
        TestUser user = newUser("changes");
        LocalDate today = clock.today();
        String routineId = day(user, today).get("id").asText();
        JsonNode seeded = addDailyTasks(user, routineId, List.of(task("A", "09:00", 60), task("B", "09:00", 60),
                task("C", "09:00", 60), task("D", "15:00", 30)));
        String d = seeded.get(3).get("id").asText();

        JsonNode refusal = read(mvc.perform(as(user, post(dailyChanges(user, today)), Map.of(
                        "delete", List.of(d),
                        "create", List.of(task("Fourth", "09:30", 15)))))
                .andExpect(error(HttpStatus.CONFLICT)));
        assertEquals("A time slot can hold at most 3 tasks.", refusal.get("message").asText());

        JsonNode tasks = day(user, today).get("tasks");
        assertEquals(4, tasks.size());
        assertNotNull(byName(tasks, "D"));
        assertFalse(names(tasks).contains("Fourth"));
    }

    @Test
    void anotherUsersRoutineAndTasksAreRefused() throws Exception {
        TestUser owner = newUser("owner");
        TestUser other = newUser("other");
        LocalDate today = clock.today();
        String routineId = day(owner, today).get("id").asText();
        String ownerTask = addDailyTasks(owner, routineId, List.of(task("Mine", "09:00", 30)))
                .get(0).get("id").asText();
        day(other, today);

        mvc.perform(as(other, post(dailyChanges(owner, today)), Map.of()))
                .andExpect(error(HttpStatus.FORBIDDEN));

        JsonNode refusal = read(mvc.perform(as(other, post(dailyChanges(other, today)),
                        Map.of("delete", List.of(ownerTask))))
                .andExpect(error(HttpStatus.NOT_FOUND)));
        assertEquals("Task not found", refusal.get("message").asText());
        assertEquals(1, day(owner, today).get("tasks").size());
    }

    @Test
    void aDayWithoutASavedPlanIsNotFound() throws Exception {
        TestUser user = newUser("changes");
        LocalDate unsaved = clock.today().plusDays(5);

        JsonNode refusal = read(mvc.perform(as(user, post(dailyChanges(user, unsaved)), Map.of()))
                .andExpect(error(HttpStatus.NOT_FOUND)));
        assertEquals("Daily routine not found", refusal.get("message").asText());
    }

    @Test
    void badInputIsRefusedAndNothingChanges() throws Exception {
        TestUser user = newUser("changes");
        LocalDate today = clock.today();
        String routineId = day(user, today).get("id").asText();
        String a = addDailyTasks(user, routineId, List.of(task("A", "09:00", 30))).get(0).get("id").asText();

        mvc.perform(as(user, post(dailyChanges(user, today)),
                        Map.of("create", List.of(task("Bad", "08:00", 0)))))
                .andExpect(error(HttpStatus.BAD_REQUEST));
        Map<String, Object> badColor = task("Bad", "08:00", 30);
        badColor.put("color", "not-a-colour");
        mvc.perform(as(user, post(dailyChanges(user, today)), Map.of("create", List.of(badColor))))
                .andExpect(error(HttpStatus.BAD_REQUEST));
        Map<String, Object> edit = task("A", "10:00", 30);
        edit.put("id", a);
        mvc.perform(as(user, post(dailyChanges(user, today)),
                        Map.of("update", List.of(edit), "delete", List.of(a))))
                .andExpect(error(HttpStatus.BAD_REQUEST));

        JsonNode tasks = day(user, today).get("tasks");
        assertEquals(List.of("A"), names(tasks));
        assertEquals("09:00", tasks.get(0).get("startTime").asText());
    }

    @Test
    void weekendChangesAreAppliedAsSentAndTheColourCursorStays() throws Exception {
        TestUser user = newUser("changes");
        JsonNode weekend = weekend(user);
        String routineId = weekend.get("id").asText();
        JsonNode seeded = addTemplateTasks(user, routineId, List.of(task("A", "09:00", 30), task("B", "11:00", 30)));
        String a = seeded.get(0).get("id").asText();
        String b = seeded.get(1).get("id").asText();
        String cursorBefore = weekend(user).get("nextColor").asText();

        Map<String, Object> created = task("Run", "07:00", 30);
        created.put("completed", true);
        Map<String, Object> moved = task("A", "10:00", 30);
        moved.put("id", a);
        JsonNode result = read(mvc.perform(as(user, post(defaultChanges(user, "WEEKEND")),
                        Map.of("create", List.of(created), "update", List.of(moved), "delete", List.of(b))))
                .andExpect(status().isOk()));
        assertEquals(1, result.get("createdIds").size());

        JsonNode after = weekend(user);
        JsonNode tasks = after.get("tasks");
        assertEquals(2, tasks.size());
        assertEquals("10:00", byName(tasks, "A").get("startTime").asText());
        JsonNode run = byName(tasks, "Run");
        assertEquals(result.get("createdIds").get(0).asText(), run.get("id").asText());
        assertTrue(run.get("color").isNull());
        assertFalse(run.has("completed"));
        assertEquals(cursorBefore, after.get("nextColor").asText());
    }

    @Test
    void aDefaultTaskOfAnotherRoutineIsNotFound() throws Exception {
        TestUser user = newUser("changes");
        String weekdayTask = addTemplateTasks(user, weekday(user).get("id").asText(), List.of(task("A", "09:00", 30)))
                .get(0).get("id").asText();
        weekend(user);

        JsonNode refusal = read(mvc.perform(as(user, post(defaultChanges(user, "WEEKEND")),
                        Map.of("delete", List.of(weekdayTask))))
                .andExpect(error(HttpStatus.NOT_FOUND)));
        assertEquals("Task not found", refusal.get("message").asText());
        assertEquals(1, weekday(user).get("tasks").size());
    }

    // ---------- helpers ----------

    private String firstCategoryId(TestUser user) throws Exception {
        return read(mvc.perform(as(user, get("/api/v1/users/" + user.id() + "/task-categories")))
                .andExpect(status().isOk())).get(0).get("id").asText();
    }

    private static String dailyChanges(TestUser user, LocalDate date) {
        return DAILY + "/" + user.id() + "/" + date + "/task-changes";
    }

    private static String defaultChanges(TestUser user, String type) {
        return DEFAULT + "/users/" + user.id() + "/task-changes?type=" + type;
    }

    private JsonNode day(TestUser user, LocalDate date) throws Exception {
        return read(mvc.perform(as(user, get(DAILY + "/" + user.id()).param("date", date.toString())))
                .andExpect(status().isOk()));
    }

    private JsonNode addDailyTasks(TestUser user, String routineId, List<Map<String, Object>> tasks)
            throws Exception {
        return read(mvc.perform(as(user, post(DAILY + "/" + routineId + "/tasks"), tasks))
                .andExpect(status().isOk()));
    }

    private JsonNode weekend(TestUser user) throws Exception {
        return read(mvc.perform(as(user, get(DEFAULT + "/users/" + user.id()).param("type", "WEEKEND")))
                .andExpect(status().isOk()));
    }

    private JsonNode weekday(TestUser user) throws Exception {
        return read(mvc.perform(as(user, get(DEFAULT + "/users/" + user.id()))).andExpect(status().isOk()));
    }

    private JsonNode addTemplateTasks(TestUser user, String routineId, List<Map<String, Object>> tasks)
            throws Exception {
        return read(mvc.perform(as(user, post(DEFAULT + "/" + routineId + "/tasks"), tasks))
                .andExpect(status().isOk()));
    }

    private static Map<String, Object> task(String name, String start, int minutes) {
        Map<String, Object> task = new HashMap<>();
        task.put("name", name);
        task.put("startTime", start);
        task.put("durationMinutes", minutes);
        return task;
    }

    private static JsonNode byName(JsonNode tasks, String name) {
        for (JsonNode task : tasks) {
            if (name.equals(task.get("name").asText())) {
                return task;
            }
        }
        throw new AssertionError("No task named " + name);
    }

    private static List<String> names(JsonNode tasks) {
        List<String> names = new java.util.ArrayList<>();
        tasks.forEach(task -> names.add(task.get("name").asText()));
        return names;
    }
}
