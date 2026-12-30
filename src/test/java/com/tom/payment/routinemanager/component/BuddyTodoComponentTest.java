package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.annotation.Autowired;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.funcs.TodoRules;
import com.tom.payment.routinemanager.service.BuddyPage;
import com.tom.payment.routinemanager.service.BuddyReply;
import com.tom.payment.routinemanager.service.aitools.BuddyChange;
import com.tom.payment.routinemanager.service.aitools.BuddyToolContext;
import com.tom.payment.routinemanager.service.aitools.BuddyTurn;
import com.tom.payment.routinemanager.service.aitools.BuddyTurnLimitException;
import com.tom.payment.routinemanager.service.aitools.TodoAiTools;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/** Flow: Buddy manages the to-do list (F030 US4). Stored rows are read back through the API. */
class BuddyTodoComponentTest extends BaseComponentTest {

    @Autowired private TodoAiTools todoTools;

    @Test
    void addListAndPartialUpdateWithClearFields() throws Exception {
        TestUser user = newUser("todoai");
        BuddyTurn turn = turn(user);
        ToolContext ctx = context(turn);

        todoTools.addTodos(ctx, List.of(
                input("Report", "Draft first", "2026-11-20", "HIGH", 60, "work & study",
                        List.of(new TodoAiTools.StepInput("Outline", true))),
                input("Milk", null, null, null, null, null, null)));
        String id = id(ctx, "Report");
        JsonNode listed = listed(ctx, false, "Report");
        assertEquals("Work & Study", listed.get("category").asText());
        assertEquals("Outline", listed.at("/steps/0/text").asText());
        assertFalse(listed(ctx, false, "Milk").has("notes"));
        assertFalse(listed(ctx, false, "Milk").has("steps"));

        todoTools.updateTodo(ctx, id, input("Big report", "", null, null, null, "", null), null);
        JsonNode updated = stored(user, id);
        assertEquals("Big report", updated.get("title").asText());
        assertEquals("Draft first", updated.get("notes").asText());
        assertEquals("HIGH", updated.get("priority").asText());
        assertEquals(60, updated.get("durationMinutes").asInt());
        assertFalse(updated.get("categoryId").isNull());
        assertTrue(updated.at("/steps/0/done").asBoolean());

        todoTools.updateTodo(ctx, id, input(null, null, null, null, null, null, null),
                List.of("notes", "dueDate", "priority", "durationMinutes", "category", "steps"));
        JsonNode cleared = stored(user, id);
        for (String field : new String[] {"notes", "dueDate", "priority", "durationMinutes", "categoryId"}) {
            assertTrue(cleared.get(field).isNull(), field);
        }
        assertEquals(0, cleared.get("steps").size());
        assertEquals(List.of(BuddyChange.Scope.TODO), turn.changeScopes().stream().map(BuddyChange::scope).toList());
    }

    @Test
    void refusalsChangeNothing() throws Exception {
        TestUser user = newUser("todoai");
        TestUser other = newUser("todoai");
        ToolContext setup = context(turn(user));
        todoTools.addTodos(setup, List.of(input("Mine", null, null, null, null, null, null)));
        String id = id(setup, "Mine");
        BuddyTurn turn = turn(user);
        ToolContext ctx = context(turn);
        TodoAiTools.TodoInput none = input(null, null, null, null, null, null, null);

        assertEquals("Not done: " + TodoRules.TITLE_REQUIRED, todoTools.addTodos(ctx, List.of(
                input("Fine", null, null, null, null, null, null), input(" ", null, null, null, null, null, null))));
        assertEquals("Not done: Unknown category 'Nope'.", todoTools.addTodos(ctx, List.of(
                input("Fine", null, null, null, null, "Nope", null))));
        assertEquals("Not done: To-do not found",
                todoTools.setTodosDone(ctx, List.of(id, UUID.randomUUID().toString()), true));
        assertTrue(todoTools.updateTodo(ctx, id, none, List.of("title")).startsWith("Not done: clearFields"));
        assertTrue(todoTools.updateTodo(ctx, id, input(null, null, "soon", null, null, null, null), null)
                .startsWith("Not done: dates"));
        BuddyTurn strangerTurn = turn(other);
        ToolContext stranger = context(strangerTurn);
        assertEquals("Not done: To-do not found",
                todoTools.updateTodo(stranger, id, input("Theirs", null, null, null, null, null, null), null));
        assertEquals("Not done: To-do not found", todoTools.proposeTodoDeletion(stranger, List.of(id)));
        assertEquals("Not done: " + TodoRules.PAST_DAY,
                todoTools.scheduleTodo(ctx, id, clock.today().minusDays(1).toString(), "09:00"));
        assertEquals("Not done: " + TodoRules.PLAN_DAY_FIRST,
                todoTools.scheduleTodo(ctx, id, clock.today().plusDays(3).toString(), "09:00"));
        assertEquals(BuddyToolContext.NO_USER, todoTools.listTodos(new ToolContext(Map.of()), false));

        assertTrue(turn.changes().isEmpty());
        assertTrue(strangerTurn.changes().isEmpty() && strangerTurn.todoDeletion().isEmpty());
        JsonNode todos = read(mvc.perform(as(user, get(todos(user)))).andExpect(status().isOk())).get("todos");
        assertEquals(1, todos.size());
        assertEquals("Mine", todos.get(0).get("title").asText());
        assertFalse(todos.get(0).get("done").asBoolean());
        assertTrue(todos.get(0).get("scheduled").isNull());
    }

    @Test
    void scheduleTickAndUnscheduleRecordTheDaysTheyTouch() throws Exception {
        TestUser user = newUser("todoai");
        LocalDate today = clock.today();
        LocalDate later = today.plusDays(2);
        ToolContext setup = context(turn(user));
        todoTools.addTodos(setup, List.of(input("Report", null, null, null, null, null, null)));
        String id = id(setup, "Report");
        mvc.perform(as(user, post("/api/routine-manager/daily-routine/" + user.id()).param("date", later.toString())))
                .andExpect(status().isOk());

        todoTools.scheduleTodo(setup, id, today.toString(), "14:00");
        BuddyTurn move = turn(user);
        todoTools.scheduleTodo(context(move), id, later.toString(), "09:00");
        assertEquals(Arrays.asList(null, today, later), dates(move));
        assertEquals("09:00", listed(setup, false, "Report").at("/scheduled/start").asText());

        BuddyTurn tick = turn(user);
        todoTools.setTodosDone(context(tick), List.of(id), true);
        assertEquals(Arrays.asList(null, later), dates(tick));
        assertTrue(openDay(user, later).at("/tasks/0/completed").asBoolean());
        assertTrue(listed(setup, true, "Report").get("done").asBoolean());
        todoTools.setTodosDone(setup, List.of(id), false);

        BuddyTurn off = turn(user);
        todoTools.unscheduleTodo(context(off), id);
        assertEquals(Arrays.asList(null, later), dates(off));
        assertTrue(stored(user, id).get("scheduled").isNull());
        BuddyTurn again = turn(user);
        todoTools.unscheduleTodo(context(again), id);
        assertTrue(again.changes().isEmpty());
    }

    @Test
    void deletionIsOnlyProposedAndReachesTheReplyWithTheChanges() throws Exception {
        TestUser user = newUser("todoai");
        doAnswer(inv -> {
            ToolContext ctx = context(inv.getArgument(3));
            todoTools.addTodos(ctx, List.of(input("Laundry", null, null, null, null, null, null)));
            String id = id(ctx, "Laundry");
            todoTools.proposeTodoDeletion(ctx, List.of(id));
            todoTools.proposeTodoDeletion(ctx, List.of(id, id));
            return BuddyReply.text("Confirm on screen.");
        }).when(buddyAi).chat(any(), any(), anyString(), any());

        JsonNode reply = read(sendBuddy(user, "delete laundry", OTHER_PAGE).andExpect(status().isOk()));
        assertEquals(1, reply.get("todoDeletion").size());
        assertEquals("Laundry", reply.at("/todoDeletion/0/title").asText());
        assertEquals("TODO", reply.at("/changes/0/scope").asText());
        assertFalse(reply.at("/changes/0").has("date"));
        stored(user, reply.at("/todoDeletion/0/id").asText());
    }

    @Test
    void theToolCallCapIsNotSwallowed() throws Exception {
        TestUser user = newUser("todoai");
        ToolContext ctx = context(new BuddyTurn(user.id(), new BuddyPage.Other(), "Other", null, 1));

        todoTools.listTodos(ctx, false);
        assertThrows(BuddyTurnLimitException.class, () -> todoTools.listTodos(ctx, false));
    }

    // ---------- helpers ----------

    private static BuddyTurn turn(TestUser user) {
        return new BuddyTurn(user.id(), new BuddyPage.Other(), "Other", null, 50);
    }

    private static ToolContext context(BuddyTurn turn) {
        return new ToolContext(BuddyToolContext.of(turn));
    }

    /** The changed views' dates; null is the to-do list itself. */
    private static List<LocalDate> dates(BuddyTurn turn) {
        return turn.changeScopes().stream().map(BuddyChange::date).toList();
    }

    private static TodoAiTools.TodoInput input(String title, String notes, String dueDate, String priority,
            Integer minutes, String category, List<TodoAiTools.StepInput> steps) {
        return new TodoAiTools.TodoInput(title, notes, dueDate, priority, minutes, category, steps);
    }

    private JsonNode listed(ToolContext ctx, boolean done, String title) throws Exception {
        for (JsonNode todo : json.readTree(todoTools.listTodos(ctx, done)).get("todos")) {
            if (title.equals(todo.get("title").asText())) {
                return todo;
            }
        }
        throw new AssertionError("no to-do " + title);
    }

    private String id(ToolContext ctx, String title) throws Exception {
        return listed(ctx, false, title).get("id").asText();
    }

    private static String todos(TestUser user) {
        return "/api/v1/users/" + user.id() + "/todos";
    }

    private JsonNode stored(TestUser user, String id) throws Exception {
        return read(mvc.perform(as(user, get(todos(user) + "/" + id))).andExpect(status().isOk()));
    }
}
