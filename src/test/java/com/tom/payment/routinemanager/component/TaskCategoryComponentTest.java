package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.repository.DailyTaskRepository;
import com.tom.payment.routinemanager.repository.TaskCategoryRepository;
import com.tom.payment.routinemanager.service.aitools.BuddyReadTools;
import com.tom.payment.routinemanager.service.aitools.DailyRoutineAiTools;
import com.tom.payment.routinemanager.service.aitools.DefaultRoutineAiTools;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/** Flow: a user manages task categories; a new user starts with 5 defaults (F026 US2, contracts/categories-api.md). */
class TaskCategoryComponentTest extends BaseComponentTest {

    @Autowired
    private TaskCategoryRepository categoryRepository;
    @Autowired
    private DailyTaskRepository dailyTaskRepository;
    @Autowired
    private DailyRoutineAiTools dailyTools;
    @Autowired
    private DefaultRoutineAiTools defaultTools;
    @Autowired
    private TransactionTemplate tx;
    @Autowired
    private BuddyReadTools readTools;

    @Test
    void newUserHasTheFiveDefaultsOrderedByName() throws Exception {
        TestUser user = newUser("cat");
        JsonNode list = list(user);
        assertEquals(List.of("Health & Fitness", "Life Caring", "Meals & Nutrition", "Rest & Leisure", "Work & Study"),
                names(list));
        assertEquals("Chores, groceries, bills, commuting, personal admin", list.get(1).get("includes").asText());
        assertEquals(5, categoryRepository.countByUserId(user.id()));
    }

    @Test
    void aCategoryIsCreatedAndRenamed() throws Exception {
        TestUser user = newUser("cat");
        JsonNode created = read(mvc.perform(as(user, post(url(user)), body("  Spiritual ", "Prayer", " ")))
                .andExpect(status().isCreated()));
        assertEquals("Spiritual", created.get("name").asText());
        assertEquals("Prayer", created.get("includes").asText());
        assertTrue(created.get("purpose").isNull());

        JsonNode renamed = read(mvc.perform(as(user, put(url(user) + "/" + created.get("id").asText()),
                body("Spirit", null, "Calm"))).andExpect(status().isOk()));
        assertEquals("Spirit", renamed.get("name").asText());
        assertEquals("Calm", renamed.get("purpose").asText());
        assertEquals(6, list(user).size());
    }

    @Test
    void defaultsHaveTheirColoursAndColourIsCreatedAndUpdated() throws Exception {
        TestUser user = newUser("cat");
        JsonNode list = list(user);
        assertEquals("blue", byName(list, "Work & Study").get("color").asText());
        assertEquals("green", byName(list, "Health & Fitness").get("color").asText());
        assertEquals("orange", byName(list, "Meals & Nutrition").get("color").asText());
        assertEquals("slate", byName(list, "Life Caring").get("color").asText());
        assertEquals("purple", byName(list, "Rest & Leisure").get("color").asText());

        JsonNode auto = read(mvc.perform(as(user, post(url(user)), body("Auto", null, null))).andExpect(status().isCreated()));
        assertTrue(auto.get("color").asText().matches("[a-z]+"), auto.toString());
        JsonNode picked = read(mvc.perform(as(user, post(url(user)), body("Picked", "pink", null, null)))
                .andExpect(status().isCreated()));
        assertEquals("pink", picked.get("color").asText());

        String id = picked.get("id").asText();
        assertEquals("peach", read(mvc.perform(as(user, put(url(user) + "/" + id), body("Picked", "peach", null, null)))
                .andExpect(status().isOk())).get("color").asText());
        assertEquals("peach", read(mvc.perform(as(user, put(url(user) + "/" + id), body("Picked", null, null, null)))
                .andExpect(status().isOk())).get("color").asText());

        mvc.perform(as(user, post(url(user)), body("Bad", "mauve", null, null))).andExpect(error(HttpStatus.BAD_REQUEST));
        mvc.perform(as(user, post(url(user)), body("Hex", "#112233", null, null))).andExpect(error(HttpStatus.BAD_REQUEST));
        mvc.perform(as(user, put(url(user) + "/" + id), body("Picked", "#112233", null, null)))
                .andExpect(error(HttpStatus.BAD_REQUEST));
    }

    @Test
    void aDuplicateNameIsRefusedIgnoringCase() throws Exception {
        TestUser user = newUser("cat");
        mvc.perform(as(user, post(url(user)), body("work & study", null, null))).andExpect(error(HttpStatus.CONFLICT));
        String lifeId = byName(list(user), "Life Caring").get("id").asText();
        mvc.perform(as(user, put(url(user) + "/" + lifeId), body("WORK & STUDY", null, null)))
                .andExpect(error(HttpStatus.CONFLICT));
        mvc.perform(as(user, put(url(user) + "/" + lifeId), body("life caring", null, null))).andExpect(status().isOk());
    }

    @Test
    void badInputAndTheLimitAreRefused() throws Exception {
        TestUser user = newUser("cat");
        mvc.perform(as(user, post(url(user)), body("  ", null, null))).andExpect(error(HttpStatus.BAD_REQUEST));
        mvc.perform(as(user, post(url(user)), body("a".repeat(41), null, null))).andExpect(error(HttpStatus.BAD_REQUEST));
        mvc.perform(as(user, post(url(user)), body("Ok", "a".repeat(301), null))).andExpect(error(HttpStatus.BAD_REQUEST));

        for (int i = 6; i <= 30; i++) {
            mvc.perform(as(user, post(url(user)), body("Extra " + i, null, null))).andExpect(status().isCreated());
        }
        mvc.perform(as(user, post(url(user)), body("One too many", null, null))).andExpect(error(HttpStatus.BAD_REQUEST));
        assertEquals(30, list(user).size());
    }

    @Test
    void anotherUsersCategoryIsNotFoundAndUntouched() throws Exception {
        TestUser owner = newUser("cat");
        TestUser other = newUser("cat");
        String id = list(owner).get(0).get("id").asText();

        mvc.perform(as(other, put(url(other) + "/" + id), body("Hijack", null, null))).andExpect(error(HttpStatus.NOT_FOUND));
        mvc.perform(as(other, delete(url(other) + "/" + id))).andExpect(error(HttpStatus.NOT_FOUND));
        mvc.perform(as(other, get(url(owner)))).andExpect(error(HttpStatus.FORBIDDEN));
        mvc.perform(as(other, put(url(other) + "/" + UUID.randomUUID()), body("X", null, null)))
                .andExpect(error(HttpStatus.NOT_FOUND));
        assertEquals("Health & Fitness", list(owner).get(0).get("name").asText());
    }

    @Test
    void deletingACategoryLeavesItsTasksUncategorised() throws Exception {
        TestUser user = newUser("cat");
        LocalDate today = clock.today();
        String categoryId = list(user).get(0).get("id").asText();
        String routineId = openDay(user, today).get("id").asText();
        Map<String, Object> task = new HashMap<>();
        task.putAll(Map.of("name", "Run", "startTime", "07:00", "durationMinutes", 30, "categoryId", categoryId));
        mvc.perform(as(user, post("/api/routine-manager/daily-routine/" + user.id() + "/" + today + "/task-changes"),
                Map.of("create", List.of(task)))).andExpect(status().isOk());
        assertEquals(categoryId, openDay(user, today).get("tasks").get(0).get("categoryId").asText());

        mvc.perform(as(user, delete(url(user) + "/" + categoryId))).andExpect(status().isNoContent());

        JsonNode stored = openDay(user, today).get("tasks").get(0);
        assertEquals("Run", stored.get("name").asText());
        assertTrue(stored.get("categoryId").isNull());
        assertEquals(4, list(user).size());
        assertEquals(routineId, openDay(user, today).get("id").asText());
    }

    @Test
    void buddyToolsSetCategoryByNameAndRefuseUnknownNamesWithoutWriting() throws Exception {
        TestUser user = newUser("cat");
        LocalDate day = clock.today().plusDays(1);
        mvc.perform(as(user, post("/api/routine-manager/daily-routine/" + user.id()).param("date", day.toString())))
                .andExpect(status().isOk());
        UUID work = UUID.fromString(byName(list(user), "Work & Study").get("id").asText());
        UUID rest = UUID.fromString(byName(list(user), "Rest & Leisure").get("id").asText());
        ToolContext uid = tools(user);

        String added = tx.execute(s -> dailyTools.addDailyTasks(uid, day.toString(), List.of(
                new DailyRoutineAiTools.DailyTaskInput("Code", "", "09:00", 60, false, null, "work & study"))));
        assertTrue(added.startsWith("Successfully"), added);
        String taskId = openDay(user, day).get("tasks").get(0).get("id").asText();
        assertEquals(work, dailyTaskRepository.findById(UUID.fromString(taskId)).orElseThrow().getCategoryId());

        String unknownAdd = tx.execute(s -> dailyTools.addDailyTasks(uid, day.toString(), List.of(
                new DailyRoutineAiTools.DailyTaskInput("Ok", "", "11:00", 30, false, null, null),
                new DailyRoutineAiTools.DailyTaskInput("Bad", "", "12:00", 30, false, null, "Spiritual"))));
        assertEquals("No tasks added. Unknown category 'Spiritual'.", unknownAdd);
        assertEquals(1, openDay(user, day).get("tasks").size());

        tx.executeWithoutResult(s -> dailyTools.updateDailyTasks(uid, day.toString(), List.of(
                new DailyRoutineAiTools.DailyTaskUpdateInput(taskId, "Code more", null, null, null, null, null, null))));
        assertEquals(work, dailyTaskRepository.findById(UUID.fromString(taskId)).orElseThrow().getCategoryId());
        tx.executeWithoutResult(s -> dailyTools.updateDailyTasks(uid, day.toString(), List.of(
                new DailyRoutineAiTools.DailyTaskUpdateInput(taskId, null, null, null, null, null, null, "Rest & Leisure"))));
        assertEquals(rest, dailyTaskRepository.findById(UUID.fromString(taskId)).orElseThrow().getCategoryId());
        String unknownUpdate = tx.execute(s -> dailyTools.updateDailyTasks(uid, day.toString(), List.of(
                new DailyRoutineAiTools.DailyTaskUpdateInput(taskId, "Renamed", null, null, null, null, null, "Nope"))));
        assertEquals("No tasks updated. Unknown category 'Nope'.", unknownUpdate);
        var stored = dailyTaskRepository.findById(UUID.fromString(taskId)).orElseThrow();
        assertEquals("Code more", stored.getName());
        assertEquals(rest, stored.getCategoryId());

        String routineId = routineId(user);
        String routineAdd = tx.execute(s -> defaultTools.addDefaultRoutineTasks(uid, routineId, List.of(
                new DefaultRoutineAiTools.TaskInput("Walk", "", "18:00", 30, null, "Rest & Leisure"))));
        assertTrue(routineAdd.startsWith("Successfully"), routineAdd);
        JsonNode walk = read(mvc.perform(as(user, get("/api/v1/default-routine/users/" + user.id()))).andExpect(status().isOk()))
                .get("tasks").get(0);
        assertEquals(rest.toString(), walk.get("categoryId").asText());
        String unknownRoutine = tx.execute(s -> defaultTools.addDefaultRoutineTasks(uid, routineId, List.of(
                new DefaultRoutineAiTools.TaskInput("Run", "", "07:00", 30, null, "Nope"))));
        assertEquals("No tasks added. Unknown category 'Nope'.", unknownRoutine);
    }

    @Test
    void buddyChangesATaskCategoryAndSeesCategoryNamesWhenReading() throws Exception {
        TestUser user = newUser("cat");
        UUID work = UUID.fromString(byName(list(user), "Work & Study").get("id").asText());
        ToolContext uid = tools(user);
        String routineId = routineId(user);
        String added = tx.execute(s -> defaultTools.addDefaultRoutineTasks(uid, routineId, List.of(
                new DefaultRoutineAiTools.TaskInput("Plan", "", "08:00", 30, null, null))));
        assertTrue(added.startsWith("Successfully"), added);
        String taskId = read(mvc.perform(as(user, get("/api/v1/default-routine/users/" + user.id()))).andExpect(status().isOk()))
                .get("tasks").get(0).get("id").asText();
        assertTrue(readTools.getDefaultRoutine(uid, "DAILY").contains("\"category\":null"));

        tx.executeWithoutResult(s -> defaultTools.updateDefaultRoutineTasks(uid, routineId, List.of(
                new DefaultRoutineAiTools.TaskUpdateInput(taskId, null, null, null, null, null, "Work & Study"))));
        assertEquals(work.toString(), read(mvc.perform(as(user, get("/api/v1/default-routine/users/" + user.id()))).andExpect(status().isOk()))
                .get("tasks").get(0).get("categoryId").asText());
        assertTrue(readTools.getDefaultRoutine(uid, "DAILY").contains("\"category\":\"Work & Study\""));

        LocalDate day = clock.today().plusDays(1);
        mvc.perform(as(user, post("/api/routine-manager/daily-routine/" + user.id()).param("date", day.toString())))
                .andExpect(status().isOk());
        mvc.perform(as(user, post("/api/routine-manager/daily-routine/" + user.id() + "/" + day + "/task-changes"),
                Map.of("create", List.of(Map.of("name", "Read", "startTime", "09:00", "durationMinutes", 30, "categoryId", work.toString())))))
                .andExpect(status().isOk());
        assertTrue(readTools.getDayPlan(uid, day.toString()).contains("\"category\":\"Work & Study\""));
    }

    private static String url(TestUser user) {
        return "/api/v1/users/" + user.id() + "/task-categories";
    }

    private JsonNode list(TestUser user) throws Exception {
        return read(mvc.perform(as(user, get(url(user)))).andExpect(status().isOk()));
    }

    private static Map<String, Object> body(String name, String includes, String purpose) {
        return body(name, null, includes, purpose);
    }

    private static Map<String, Object> body(String name, String color, String includes, String purpose) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("color", color);
        body.put("includes", includes);
        body.put("purpose", purpose);
        return body;
    }

    private static List<String> names(JsonNode categories) {
        List<String> names = new java.util.ArrayList<>();
        categories.forEach(c -> names.add(c.get("name").asText()));
        return names;
    }

    private static JsonNode byName(JsonNode categories, String name) {
        for (JsonNode c : categories) {
            if (name.equals(c.get("name").asText())) {
                return c;
            }
        }
        throw new AssertionError("No category named " + name);
    }
}
