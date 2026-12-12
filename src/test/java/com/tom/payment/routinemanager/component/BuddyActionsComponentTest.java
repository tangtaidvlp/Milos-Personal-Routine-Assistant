package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Limit;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.ActivityRecord;
import com.tom.payment.routinemanager.repository.ActivityRecordRepository;
import com.tom.payment.routinemanager.repository.DailyRoutineRepository;
import com.tom.payment.routinemanager.repository.PersonalGoalRepository;
import com.tom.payment.routinemanager.repository.UserRepository;
import com.tom.payment.routinemanager.service.BuddyReply;
import com.tom.payment.routinemanager.service.aitools.BuddyReadTools;
import com.tom.payment.routinemanager.service.aitools.BuddyToolContext;
import com.tom.payment.routinemanager.service.aitools.BuddyTurn;
import com.tom.payment.routinemanager.service.aitools.DailyRoutineAiTools;
import com.tom.payment.routinemanager.service.aitools.DefaultRoutineAiTools;
import com.tom.payment.routinemanager.service.aitools.ReflectionAiTools;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Flow: from any page Buddy can act on any day, routine or reflection, and the reply says what changed
 * so the page in view reloads (F022 US3). The model is the {@code buddyAi} spy: it calls the real tool
 * beans with the turn's tool context. Today is Wednesday 2026-11-18 (test clock).
 */
class BuddyActionsComponentTest extends BaseComponentTest {

    @Autowired private DailyRoutineAiTools dailyTools;
    @Autowired private DefaultRoutineAiTools routineTools;
    @Autowired private ReflectionAiTools reflectionTools;
    @Autowired private BuddyReadTools readTools;
    @Autowired private ActivityRecordRepository activityRepository;
    @Autowired private DailyRoutineRepository dailyRoutineRepository;
    @Autowired private PersonalGoalRepository goalRepository;
    @Autowired private UserRepository userRepository;

    @Test
    void routineChangeFromThePersonalTargetPage() throws Exception {
        TestUser user = newUser("actions");
        String weekday = routineId(user);
        actAs(ctx -> routineTools.addDefaultRoutineTasks(ctx, weekday,
                List.of(new DefaultRoutineAiTools.TaskInput("Stretch", "", "06:30", 15, null, null))));

        JsonNode reply = read(sendBuddy(user, "add stretching to my weekdays", PERSONAL_TARGET_PAGE).andExpect(status().isOk()));
        assertEquals(1, reply.get("changes").size());
        assertEquals("ROUTINE", reply.at("/changes/0/scope").asText());
        assertEquals("DAILY", reply.at("/changes/0/routineType").asText());
        assertFalse(reply.at("/changes/0").has("date"));
        JsonNode tasks = read(mvc.perform(as(user, get("/api/v1/default-routine/users/" + user.id()))).andExpect(status().isOk())).get("tasks");
        assertEquals("Stretch", tasks.get(0).get("name").asText());
    }

    @Test
    void dayChangeFromTheReflectionPageIsRecordedAsBuddy() throws Exception {
        TestUser user = newUser("actions");
        LocalDate tomorrow = clock.today().plusDays(1);
        seedPlan(user, tomorrow, "Gym");
        actAs(ctx -> {
            JsonNode plan = readJson(readTools.getDayPlan(ctx, tomorrow.toString()));
            dailyTools.updateDailyTasks(ctx, tomorrow.toString(), List.of(new DailyRoutineAiTools.DailyTaskUpdateInput(
                    plan.at("/tasks/0/id").asText(), "Gym at 7", null, "07:00", null, null, null, null)));
        });

        JsonNode reply = read(sendBuddy(user, "I'll go to the gym earlier tomorrow", reflectionPage(clock.today().minusDays(1)))
                .andExpect(status().isOk()));
        assertEquals(1, reply.get("changes").size());
        assertEquals("DAY", reply.at("/changes/0/scope").asText());
        assertEquals(tomorrow.toString(), reply.at("/changes/0/date").asText());
        JsonNode plan = read(mvc.perform(as(user, get("/api/routine-manager/daily-routine/" + user.id()).param("date", tomorrow.toString())))
                .andExpect(status().isOk()));
        assertEquals("Gym at 7", plan.at("/tasks/0/name").asText());
        List<ActivityRecord> records = activityRepository.findByUserIdAndActorAndOccurredAtGreaterThanEqualOrderByOccurredAtDesc(
                user.id(), ActivityActor.BUDDY, Instant.EPOCH, Limit.of(10));
        assertTrue(records.stream().anyMatch(r -> "Gym at 7".equals(r.getTaskName())));
    }

    @Test
    void reflectionChangeFromTheTodayPage() throws Exception {
        TestUser user = newUser("actions");
        LocalDate today = clock.today();
        seedPlan(user, today, "Run");
        mvc.perform(as(user, post("/api/routine-manager/daily-reflection/" + user.id() + "/" + today))).andExpect(status().isOk());
        actAs(ctx -> {
            JsonNode reflection = readJson(reflectionTools.getReflection(ctx, today.toString()));
            reflectionTools.updateReflectionTasks(ctx, today.toString(), List.of(new ReflectionAiTools.ReflectionTaskUpdate(
                    reflection.at("/tasks/0/id").asText(), null, null, "08:00", null, null)));
        });

        JsonNode reply = read(sendBuddy(user, "I ran at 8", todayPage(today)).andExpect(status().isOk()));
        assertEquals("REFLECTION", reply.at("/changes/0/scope").asText());
        assertEquals(today.toString(), reply.at("/changes/0/date").asText());
        JsonNode reflection = read(mvc.perform(as(user, get("/api/routine-manager/daily-reflection/" + user.id() + "/" + today)))
                .andExpect(status().isOk()));
        assertEquals("08:00", reflection.at("/tasks/0/startTime").asText());
    }

    @Test
    void pastDayRuleStillRefusesAndReportsNoChange() throws Exception {
        TestUser user = newUser("actions");
        LocalDate yesterday = clock.today().minusDays(1);
        seedPlan(user, yesterday, "Old");
        AtomicReference<String> result = new AtomicReference<>();
        actAs(ctx -> result.set(dailyTools.addDailyTasks(ctx, yesterday.toString(), List.of(
                new DailyRoutineAiTools.DailyTaskInput("New", "", "09:00", 30, false, null, null)))));

        JsonNode reply = read(sendBuddy(user, "add a task yesterday", todayPage(clock.today())).andExpect(status().isOk()));
        assertTrue(result.get().startsWith("Cannot add new scheduled tasks to a past daily routine"));
        assertEquals(0, reply.get("changes").size());
        JsonNode plan = read(mvc.perform(as(user, get("/api/routine-manager/daily-routine/" + user.id()).param("date", yesterday.toString())))
                .andExpect(status().isOk()));
        assertEquals(1, plan.get("tasks").size());
    }

    @Test
    void aGoalIsOnlyProposedNeverSaved() throws Exception {
        TestUser user = newUser("actions");
        doAnswer(inv -> {
            BuddyTurn turn = inv.getArgument(3);
            turn.goalTool().proposeGoal("Be in bed by 11 PM", null, null);
            return new BuddyReply("Confirm it on screen.", turn.goalTool().proposal().orElse(null));
        }).when(buddyAi).chat(any(), any(), anyString(), any());

        JsonNode reply = read(sendBuddy(user, "sleep goal", OTHER_PAGE).andExpect(status().isOk()));
        assertEquals("ADD", reply.at("/goalProposal/action").asText());
        assertEquals(0, reply.get("changes").size());
        assertEquals(0, goalRepository.countByUserId(user.id()));
    }

    @Test
    void readingADayWithNoPlanCreatesNothing() throws Exception {
        TestUser user = newUser("actions");
        LocalDate day = clock.today().plusDays(5);
        AtomicReference<String> result = new AtomicReference<>();
        actAs(ctx -> result.set(readTools.getDayPlan(ctx, day.toString())));

        sendBuddy(user, "what is planned?", OTHER_PAGE).andExpect(status().isOk());
        assertTrue(readJson(result.get()).get("noPlan").asBoolean());
        assertTrue(dailyRoutineRepository.findByUserAndDate(userRepository.findById(user.id()).orElseThrow(), day).isEmpty());
    }

    @Test
    void theNinthToolCallEndsTheMessageButTheChangesAreStillReported() throws Exception {
        TestUser user = newUser("actions");
        String weekday = routineId(user);
        actAs(ctx -> {
            for (int i = 1; i <= 9; i++) { // the 9th throws, as it ends Spring AI's tool loop
                routineTools.addDefaultRoutineTasks(ctx, weekday,
                        List.of(new DefaultRoutineAiTools.TaskInput("Task " + i, "", "0" + (i % 9) + ":00", 10, null, null)));
            }
        });

        JsonNode reply = read(sendBuddy(user, "add lots", OTHER_PAGE).andExpect(status().isOk()));
        assertTrue(reply.get("reply").asText().startsWith("I made these changes"));
        assertEquals(1, reply.get("changes").size());
        JsonNode tasks = read(mvc.perform(as(user, get("/api/v1/default-routine/users/" + user.id()))).andExpect(status().isOk())).get("tasks");
        assertEquals(8, tasks.size());
    }

    @Test
    void readToolsWorkOutsideAnyRequestOrTransaction() throws Exception {
        TestUser user = newUser("actions");
        LocalDate day = clock.today().plusDays(1);
        seedPlan(user, day, "Gym");
        addRoutineTasks(user, routineId(user), "Stretch", "06:30");
        ToolContext ctx = tools(user); // no turn: a direct call, on the test thread

        assertEquals("Gym", readJson(readTools.getDayPlan(ctx, day.toString())).at("/tasks/0/name").asText());
        JsonNode routine = readJson(readTools.getDefaultRoutine(ctx, "DAILY"));
        assertEquals("Stretch", routine.at("/tasks/0/name").asText());
        assertEquals("DAILY", routine.get("type").asText());
    }

    @Test
    void defaultRoutineWriteToolsWorkOutsideAnyTransaction() throws Exception {
        TestUser user = newUser("actions");
        String routineId = routineId(user);
        String taskId = addRoutineTasks(user, routineId, "Stretch", "06:30").get(0).get("id").asText();
        ToolContext ctx = tools(user); // direct call on the test thread: no tx, no open session

        String updated = routineTools.updateDefaultRoutineTasks(ctx, routineId, List.of(
                new DefaultRoutineAiTools.TaskUpdateInput(taskId, "Renamed", null, null, null, null, "Work & Study")));
        assertTrue(updated.startsWith("Successfully"), updated);
        JsonNode task = read(mvc.perform(as(user, get("/api/v1/default-routine/users/" + user.id()))).andExpect(status().isOk())).at("/tasks/0");
        assertEquals("Renamed", task.get("name").asText());
        assertTrue(task.hasNonNull("categoryId"), task.toString());

        String deleted = routineTools.deleteDefaultRoutineTasks(ctx, routineId, List.of(taskId));
        assertTrue(deleted.startsWith("Successfully"), deleted);
        assertEquals(0, read(mvc.perform(as(user, get("/api/v1/default-routine/users/" + user.id()))).andExpect(status().isOk())).get("tasks").size());
    }

    @Test
    void theMockAddsATaskToTheDayInView() throws Exception {
        TestUser user = newUser("actions");
        LocalDate today = clock.today();
        openDay(user, today);

        JsonNode reply = read(sendBuddy(user, "add Yoga at 18:00", todayPage(today)).andExpect(status().isOk()));
        assertEquals("DAY", reply.at("/changes/0/scope").asText());
        assertEquals(today.toString(), reply.at("/changes/0/date").asText());
        JsonNode tasks = openDay(user, today).get("tasks");
        assertEquals("Yoga", tasks.get(0).get("name").asText());
        assertEquals("18:00", tasks.get(0).get("startTime").asText());
    }

    // ---------- helpers ----------

    /** The model's turn: runs these tool calls with the tool context the server built for the message. */
    private void actAs(Consumer<ToolContext> calls) {
        doAnswer(inv -> {
            BuddyTurn turn = inv.getArgument(3);
            calls.accept(new ToolContext(BuddyToolContext.of(turn)));
            return BuddyReply.text("Done.");
        }).when(buddyAi).chat(any(), any(), anyString(), any());
    }

    private JsonNode readJson(String text) {
        try {
            return json.readTree(text);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(text, e);
        }
    }

    private void seedPlan(TestUser user, LocalDate date, String taskName) throws Exception {
        String planId = read(mvc.perform(as(user, post("/api/routine-manager/daily-routine/" + user.id())
                .param("date", date.toString()))).andExpect(status().isOk())).get("id").asText();
        mvc.perform(as(user, post("/api/routine-manager/daily-routine/" + planId + "/tasks"),
                List.of(Map.of("name", taskName, "startTime", "09:00", "durationMinutes", 30)))).andExpect(status().isOk());
    }
}
