package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Limit;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.ActivityKind;
import com.tom.payment.routinemanager.model.ActivityRecord;
import com.tom.payment.routinemanager.repository.ActivityRecordRepository;
import com.tom.payment.routinemanager.repository.DailyRoutineRepository;
import com.tom.payment.routinemanager.service.BuddyReply;
import com.tom.payment.routinemanager.service.aitools.BuddyToolContext;
import com.tom.payment.routinemanager.service.aitools.BuddyTurn;
import com.tom.payment.routinemanager.service.aitools.DailyRoutineAiTools;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Flow: with no plan for today, the check-in offers to copy the routine and Buddy's chat tool does it
 * (F023 US2). The model is the {@code buddyAi} spy calling the real tool. Today is Wednesday 2026-11-18.
 */
class CopyRoutineComponentTest extends BaseComponentTest {

    @Autowired private DailyRoutineAiTools dailyTools;
    @Autowired private ActivityRecordRepository activityRepository;
    @Autowired private DailyRoutineRepository dailyRoutineRepository;

    @Test
    void anEmptyDayGetsTheCheckInOfferAndThenTheRoutine() throws Exception {
        LocalDate today = clock.today();
        TestUser user = userWithEmptyToday(today);

        String offer = checkIn(user).at("/message/content").asText();
        assertTrue(offer.contains("copy your routine"), offer);
        assertTrue(offer.contains("plan it together"), offer);

        AtomicReference<String> result = new AtomicReference<>();
        copyThen(today, result);
        JsonNode reply = read(sendBuddy(user, "yes, copy it", todayPage(today)).andExpect(status().isOk()));

        assertEquals("Copied the routine into the plan for " + today + ".", result.get());
        assertEquals(1, reply.get("changes").size());
        assertEquals("DAY", reply.at("/changes/0/scope").asText());
        assertEquals(today.toString(), reply.at("/changes/0/date").asText());
        assertEquals(List.of("Run", "Read"), taskNames(user, today));
        List<ActivityRecord> resets = activityRepository.findByUserIdAndActorAndOccurredAtGreaterThanEqualOrderByOccurredAtDesc(
                user.id(), ActivityActor.BUDDY, Instant.EPOCH, Limit.of(10));
        assertEquals(1, resets.stream().filter(r -> r.getKind() == ActivityKind.DAY_RESET && r.getDay().equals(today)).count());
    }

    @Test
    void theCopiedTaskKeepsTheRoutineItemsCategory() throws Exception {
        LocalDate today = clock.today();
        TestUser user = userWithEmptyToday(today);
        String categoryId = read(mvc.perform(as(user, get("/api/v1/users/" + user.id() + "/task-categories")))
                .andExpect(status().isOk())).get(0).get("id").asText();
        JsonNode run = read(mvc.perform(as(user, get("/api/v1/default-routine/users/" + user.id())))
                .andExpect(status().isOk())).get("tasks").get(0);
        mvc.perform(as(user, post("/api/v1/default-routine/users/" + user.id() + "/task-changes?type=DAILY"),
                Map.of("update", List.of(Map.of("id", run.get("id").asText(), "name", run.get("name").asText(),
                        "startTime", run.get("startTime").asText(), "durationMinutes", 30, "categoryId", categoryId)))))
                .andExpect(status().isOk());

        copyThen(today, new AtomicReference<>());
        sendBuddy(user, "yes, copy it", todayPage(today)).andExpect(status().isOk());

        for (JsonNode task : openDay(user, today).get("tasks")) {
            boolean isRun = run.get("name").asText().equals(task.get("name").asText());
            assertEquals(isRun ? categoryId : null, task.get("categoryId").isNull() ? null : task.get("categoryId").asText());
        }
    }

    @Test
    void aDayWithTasksIsRefusedAndUnchanged() throws Exception {
        LocalDate today = clock.today();
        TestUser user = userWithEmptyToday(today);
        mvc.perform(as(user, post("/api/routine-manager/daily-routine/" + user.id() + "/" + today + "/reset")))
                .andExpect(status().isNoContent()); // fills the day

        AtomicReference<String> result = new AtomicReference<>();
        copyThen(today, result);
        JsonNode reply = read(sendBuddy(user, "copy again", todayPage(today)).andExpect(status().isOk()));

        assertEquals("Not done: " + today + " already has tasks.", result.get());
        assertEquals(0, reply.get("changes").size());
        assertEquals(List.of("Run", "Read"), taskNames(user, today));
    }

    @Test
    void aPastDayIsRefused() throws Exception {
        LocalDate today = clock.today();
        TestUser user = userWithEmptyToday(today);
        LocalDate yesterday = today.minusDays(1);

        AtomicReference<String> result = new AtomicReference<>();
        copyThen(yesterday, result);
        JsonNode reply = read(sendBuddy(user, "copy yesterday", todayPage(today)).andExpect(status().isOk()));

        assertTrue(result.get().startsWith("Cannot copy the routine into a past day"), result.get());
        assertEquals(0, reply.get("changes").size());
    }

    @Test
    void aDayBeyondTheAheadPlanningLimitIsRefusedAndNotCreated() throws Exception {
        LocalDate today = clock.today();
        TestUser user = userWithEmptyToday(today);
        LocalDate tooFar = today.plusDays(8);

        AtomicReference<String> result = new AtomicReference<>();
        copyThen(tooFar, result);
        JsonNode reply = read(sendBuddy(user, "copy next week", todayPage(today)).andExpect(status().isOk()));

        assertTrue(result.get().contains("Days more than 7 days ahead can't be planned"), result.get());
        assertEquals(0, reply.get("changes").size());
        assertTrue(dailyRoutineRepository.findAll().stream()
                .noneMatch(r -> r.getUser().getId().equals(user.id()) && tooFar.equals(r.getDate())));
    }

    @Test
    void theCopyCountsTowardsTheToolCallCap() throws Exception {
        LocalDate today = clock.today();
        TestUser user = userWithEmptyToday(today);
        doAnswer(inv -> {
            ToolContext ctx = new ToolContext(BuddyToolContext.of(inv.<BuddyTurn>getArgument(3)));
            for (int i = 0; i < 9; i++) { // the 9th throws, as it ends Spring AI's tool loop
                dailyTools.copyRoutineToDay(ctx, today.toString());
            }
            return BuddyReply.text("Done.");
        }).when(buddyAi).chat(any(), any(), anyString(), any());

        JsonNode reply = read(sendBuddy(user, "copy", todayPage(today)).andExpect(status().isOk()));

        assertTrue(reply.get("reply").asText().startsWith("I made these changes"), reply.toString());
        assertEquals(1, reply.get("changes").size());
    }

    // ---------- helpers ----------

    /** A user made yesterday, with a routine of Run and Read and a plan for today that was then cleared. */
    private TestUser userWithEmptyToday(LocalDate today) throws Exception {
        clock.setToday(today.minusDays(1));
        TestUser user = newUser("copy");
        addRoutineTasks(user, routineId(user), "Run", "06:00", "Read", "21:00");
        clock.setToday(today);
        List<String> ids = new java.util.ArrayList<>();
        for (JsonNode task : openDay(user, today).get("tasks")) {
            ids.add(task.get("id").asText());
        }
        mvc.perform(as(user, delete("/api/routine-manager/daily-routine/tasks").param("taskIds", ids.toArray(String[]::new))))
                .andExpect(status().isNoContent());
        assertEquals(List.of(), taskNames(user, today));
        return user;
    }

    private List<String> taskNames(TestUser user, LocalDate day) throws Exception {
        List<String> names = new java.util.ArrayList<>();
        openDay(user, day).get("tasks").forEach(t -> names.add(t.get("name").asText()));
        return names;
    }

    /** The model's turn: calls copyRoutineToDay with the turn's tool context. */
    private void copyThen(LocalDate day, AtomicReference<String> result) {
        doAnswer(inv -> {
            result.set(dailyTools.copyRoutineToDay(new ToolContext(BuddyToolContext.of(inv.<BuddyTurn>getArgument(3))), day.toString()));
            return BuddyReply.text("Done.");
        }).when(buddyAi).chat(any(), any(), anyString(), any());
    }
}
