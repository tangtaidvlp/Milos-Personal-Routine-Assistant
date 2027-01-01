package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.funcs.TodoRules;
import com.tom.payment.routinemanager.model.Todo;
import com.tom.payment.routinemanager.model.TodoStep;
import com.tom.payment.routinemanager.repository.TodoRepository;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

import jakarta.persistence.EntityManagerFactory;

/** Flow: a user keeps a to-do list (F030, contracts/todos-api.md). Input edge cases are in unit/TodoRulesTest. */
class TodoComponentTest extends BaseComponentTest {

    private static final int CAP = 500;

    @Autowired
    private TodoRepository todoRepository;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void aTitleIsEnoughAndOpenToDosAreListedNewestFirst() throws Exception {
        TestUser user = newUser("todos");
        JsonNode created = read(create(user, Map.of("title", "  Buy milk ")).andExpect(status().isCreated()));
        assertEquals("Buy milk", created.get("title").asText());
        assertFalse(created.get("done").asBoolean());
        assertTrue(created.get("scheduled").isNull());
        assertEquals(0, created.get("steps").size());

        clock.advance(Duration.ofMinutes(1));
        create(user, Map.of("title", "Walk")).andExpect(status().isCreated());

        JsonNode list = list(user);
        assertEquals(CAP, list.get("limit").asInt());
        assertEquals("Walk", list.at("/todos/0/title").asText());
        assertEquals("Buy milk", list.at("/todos/1/title").asText());
    }

    @Test
    void replaceChangesEveryFieldAndReordersSteps() throws Exception {
        TestUser user = newUser("todos");
        String categoryId = firstCategoryId(user);
        String id = createId(user, Map.of("title", "Report", "notes", "Draft", "dueDate", "2026-11-20",
                "priority", "HIGH", "durationMinutes", 45, "categoryId", categoryId,
                "steps", List.of(step("One", false), step("Two", true))));
        JsonNode stored = read(mvc.perform(as(user, get(url(user, id)))).andExpect(status().isOk()));
        assertEquals("2026-11-20", stored.get("dueDate").asText());
        assertEquals("HIGH", stored.get("priority").asText());
        assertEquals(categoryId, stored.get("categoryId").asText());

        mvc.perform(as(user, put(url(user, id)), Map.of("title", "Report v2",
                        "steps", List.of(step("Two", false), step("Three", true), step("One", false)))))
                .andExpect(status().isOk());

        JsonNode replaced = list(user).at("/todos/0");
        assertEquals("Report v2", replaced.get("title").asText());
        for (String cleared : List.of("notes", "dueDate", "priority", "durationMinutes", "categoryId")) {
            assertTrue(replaced.get(cleared).isNull(), cleared);
        }
        assertEquals("Two", replaced.at("/steps/0/text").asText());
        assertEquals("Three", replaced.at("/steps/1/text").asText());
        assertTrue(replaced.at("/steps/1/done").asBoolean());
        assertEquals("One", replaced.at("/steps/2/text").asText());
    }

    @Test
    void tickingMovesToDoneUntickingReopensAndDeleteRemoves() throws Exception {
        TestUser user = newUser("todos");
        String id = createId(user, Map.of("title", "Laundry", "steps", List.of(step("Wash", false))));

        JsonNode ticked = read(setDone(user, id, true).andExpect(status().isOk()));
        assertTrue(ticked.get("done").asBoolean());
        assertFalse(ticked.get("completedAt").isNull());
        assertEquals(0, list(user).get("todos").size());
        assertEquals("Laundry", donePage(user, 0).at("/todos/0/title").asText());

        setDone(user, id, false).andExpect(status().isOk());
        assertEquals(1, list(user).get("todos").size());
        assertEquals(0, donePage(user, 0).get("todos").size());

        mvc.perform(as(user, delete(url(user, id)))).andExpect(status().isNoContent());
        mvc.perform(as(user, get(url(user, id)))).andExpect(error(HttpStatus.NOT_FOUND));
    }

    @Test
    void doneToDosComeInPagesOfFifty() throws Exception {
        TestUser user = newUser("todos");
        seed(user, 51, OffsetDateTime.now(clock));

        JsonNode first = donePage(user, 0);
        assertEquals(50, first.get("todos").size());
        assertTrue(first.get("hasMore").asBoolean());
        assertEquals(51, first.get("total").asInt());
        assertEquals(1, first.at("/todos/0/steps").size());
        JsonNode second = donePage(user, 1);
        assertEquals(1, second.get("todos").size());
        assertFalse(second.get("hasMore").asBoolean());
        assertEquals(51, second.get("total").asInt());
    }

    @Test
    void listingManyToDosTakesNoMoreQueriesThanListingTwo() throws Exception {
        TestUser few = newUser("todos");
        seed(few, 2, null);
        TestUser many = newUser("todos");
        seed(many, CAP, null);

        assertEquals(statementsToList(few), statementsToList(many));
    }

    @Test
    void invalidInputIsRefusedAndNothingIsStored() throws Exception {
        TestUser user = newUser("todos");
        TestUser other = newUser("todos");
        assertEquals(TodoRules.TITLE_REQUIRED,
                message(create(user, Map.of("title", "  ")).andExpect(error(HttpStatus.BAD_REQUEST))));
        assertEquals(TodoRules.BAD_PRIORITY,
                message(create(user, Map.of("title", "a", "priority", "URGENT")).andExpect(error(HttpStatus.BAD_REQUEST))));
        assertEquals("Unknown category", message(create(user, Map.of("title", "a", "categoryId", firstCategoryId(other)))
                .andExpect(error(HttpStatus.BAD_REQUEST))));
        String badDate = message(create(user, Map.of("title", "a", "dueDate", "soon"))
                .andExpect(error(HttpStatus.BAD_REQUEST)));
        assertEquals("Malformed request body", badDate);
        assertEquals(0, list(user).get("todos").size());

        String id = createId(user, Map.of("title", "a"));
        mvc.perform(as(user, put(url(user, id) + "/done"), Map.of())).andExpect(error(HttpStatus.BAD_REQUEST));
    }

    @Test
    void anotherUsersToDoIsNotFoundAndTheirPathIsForbidden() throws Exception {
        TestUser owner = newUser("todos");
        TestUser other = newUser("todos");
        String id = createId(owner, Map.of("title", "Mine"));

        mvc.perform(as(other, get(url(other, id)))).andExpect(error(HttpStatus.NOT_FOUND));
        mvc.perform(as(other, put(url(other, id)), Map.of("title", "Stolen"))).andExpect(error(HttpStatus.NOT_FOUND));
        setDone(other, id, true).andExpect(error(HttpStatus.NOT_FOUND));
        mvc.perform(as(other, put(url(other, id) + "/schedule"), Map.of("date", "2026-11-18", "startTime", "10:00")))
                .andExpect(error(HttpStatus.NOT_FOUND));
        mvc.perform(as(other, delete(url(other, id) + "/schedule"))).andExpect(error(HttpStatus.NOT_FOUND));
        mvc.perform(as(other, delete(url(other, id)))).andExpect(error(HttpStatus.NOT_FOUND));
        mvc.perform(as(other, get(url(owner)))).andExpect(error(HttpStatus.FORBIDDEN));
        assertEquals("Mine", list(owner).at("/todos/0/title").asText());
    }

    @Test
    void openToDosPastTheCapAreRefusedOnCreateAndReopen() throws Exception {
        TestUser user = newUser("todos");
        String done = createId(user, Map.of("title", "Done already"));
        setDone(user, done, true).andExpect(status().isOk());
        seed(user, CAP, null);

        assertEquals(TodoRules.limitReached(CAP),
                message(create(user, Map.of("title", "One too many")).andExpect(error(HttpStatus.CONFLICT))));
        assertEquals(TodoRules.limitReached(CAP),
                message(setDone(user, done, false).andExpect(error(HttpStatus.CONFLICT))));
        assertEquals(CAP, todoRepository.countByUserIdAndCompletedAtIsNull(user.id()));
    }

    @Test
    void deletingACategoryLeavesItsToDosUncategorised() throws Exception {
        TestUser user = newUser("todos");
        String categoryId = firstCategoryId(user);
        createId(user, Map.of("title", "Tagged", "categoryId", categoryId));

        mvc.perform(as(user, delete("/api/v1/users/" + user.id() + "/task-categories/" + categoryId)))
                .andExpect(status().isNoContent());

        assertTrue(list(user).at("/todos/0/categoryId").isNull());
    }

    private void seed(TestUser user, int count, OffsetDateTime completedAt) {
        List<Todo> todos = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Todo todo = new Todo();
            todo.setUserId(user.id());
            todo.setTitle("Seeded " + i);
            todo.setCreatedAt(OffsetDateTime.now(clock));
            todo.setCompletedAt(completedAt);
            todo.getSteps().add(new TodoStep("Step of " + i, false));
            todos.add(todo);
        }
        todoRepository.saveAll(todos);
    }

    private long statementsToList(TestUser user) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        list(user);
        long statements = statistics.getPrepareStatementCount();
        statistics.setStatisticsEnabled(false);
        return statements;
    }

    private JsonNode list(TestUser user) throws Exception {
        return read(mvc.perform(as(user, get(url(user)))).andExpect(status().isOk()));
    }

    private JsonNode donePage(TestUser user, int page) throws Exception {
        return read(mvc.perform(as(user, get(url(user) + "/done").param("page", String.valueOf(page))))
                .andExpect(status().isOk()));
    }

    private ResultActions create(TestUser user, Map<String, Object> request) throws Exception {
        return mvc.perform(as(user, post(url(user)), request));
    }

    private String createId(TestUser user, Map<String, Object> request) throws Exception {
        return read(create(user, request).andExpect(status().isCreated())).get("id").asText();
    }

    private ResultActions setDone(TestUser user, String id, boolean done) throws Exception {
        return mvc.perform(as(user, put(url(user, id) + "/done"), Map.of("done", done)));
    }

    private String message(ResultActions result) throws Exception {
        return read(result).get("message").asText();
    }

    private String firstCategoryId(TestUser user) throws Exception {
        return read(mvc.perform(as(user, get("/api/v1/users/" + user.id() + "/task-categories")))
                .andExpect(status().isOk())).get(0).get("id").asText();
    }

    private static Map<String, Object> step(String text, boolean done) {
        return Map.of("text", text, "done", done);
    }

    private static String url(TestUser user) {
        return "/api/v1/users/" + user.id() + "/todos";
    }

    private static String url(TestUser user, String id) {
        return url(user) + "/" + id;
    }
}
