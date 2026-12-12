package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.service.BuddyPrompt;
import com.tom.payment.routinemanager.service.BuddyReply;
import com.tom.payment.routinemanager.service.aitools.BuddyToolContext;
import com.tom.payment.routinemanager.service.aitools.BuddyTurn;
import com.tom.payment.routinemanager.service.aitools.DailyRoutineAiTools;
import com.tom.payment.routinemanager.service.chat.ChatContext;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Flow: Buddy changes data and then its reply fails; the user is still told, and Buddy remembers
 * (F022 US4). Today is Wednesday 2026-11-18 (test clock).
 */
class BuddyPartialFailureComponentTest extends BaseComponentTest {

    private static final String SUMMARY = "Added \"Yoga\" (18:00) to the plan for 2026-11-18";

    @Autowired
    private DailyRoutineAiTools dailyTools;

    @Test
    void failureAfterAChangeAnswers200WithTheChangesAndRemembersThem() throws Exception {
        TestUser user = newUser("partial");
        LocalDate today = clock.today();
        openDay(user, today);
        addYogaThen(true);

        JsonNode reply = read(sendBuddy(user, "add yoga", todayPage(today)).andExpect(status().isOk()));
        assertTrue(reply.get("reply").asText().contains(SUMMARY), reply.toString());
        assertTrue(reply.get("goalProposal").isNull());
        assertEquals("DAY", reply.at("/changes/0/scope").asText());
        assertEquals(today.toString(), reply.at("/changes/0/date").asText());
        JsonNode messages = buddyHistory(user).get("messages");
        assertEquals(2, messages.size());
        assertEquals("add yoga", messages.get(0).get("content").asText());
        assertEquals(reply.get("reply").asText(), messages.get(1).get("content").asText());

        doAnswer(inv -> BuddyReply.text("ok")).when(buddyAi).chat(any(), any(), anyString(), any());
        sendBuddy(user, "thanks", OTHER_PAGE).andExpect(status().isOk());
        ArgumentCaptor<BuddyPrompt> prompt = ArgumentCaptor.forClass(BuddyPrompt.class);
        ArgumentCaptor<ChatContext> context = ArgumentCaptor.forClass(ChatContext.class);
        verify(buddyAi, atLeastOnce()).chat(prompt.capture(), context.capture(), anyString(), any());
        ChatContext last = context.getAllValues().get(context.getAllValues().size() - 1);
        assertTrue(last.recentMessages().get(1).getText().contains(SUMMARY));
        assertTrue(prompt.getAllValues().get(prompt.getAllValues().size() - 1).systemText().contains("Yoga"),
                "the activity history (F020) lists Buddy's change");
    }

    @Test
    void blankReplyAfterAChangeIsTheSameAnswer() throws Exception {
        TestUser user = newUser("partial");
        LocalDate today = clock.today();
        openDay(user, today);
        addYogaThen(false);

        JsonNode reply = read(sendBuddy(user, "add yoga", todayPage(today)).andExpect(status().isOk()));
        assertTrue(reply.get("reply").asText().contains(SUMMARY), reply.toString());
        assertEquals(2, buddyHistory(user).get("messages").size());
    }

    @Test
    void failureWithNoChangeIs503AndNothingIsStored() throws Exception {
        TestUser user = newUser("partial");
        doThrow(new RuntimeException("down")).when(buddyAi).chat(any(), any(), anyString(), any());

        sendBuddy(user, "hello", OTHER_PAGE).andExpect(error(HttpStatus.SERVICE_UNAVAILABLE));
        assertEquals(0, buddyHistory(user).get("messages").size());
        mvc.perform(as(user, post("/api/v1/users/" + user.id() + "/buddy/messages"), Map.of("message", "hi", "page", OTHER_PAGE)))
                .andExpect(error(HttpStatus.SERVICE_UNAVAILABLE));
    }

    private void addYogaThen(boolean fail) {
        doAnswer(inv -> {
            BuddyTurn turn = inv.getArgument(3);
            ToolContext ctx = new ToolContext(BuddyToolContext.of(turn));
            dailyTools.addDailyTasks(ctx, clock.today().toString(),
                    List.of(new DailyRoutineAiTools.DailyTaskInput("Yoga", "", "18:00", 30, false, null, null)));
            if (fail) {
                throw new RuntimeException("provider down");
            }
            return BuddyReply.text("  ");
        }).when(buddyAi).chat(any(), any(), anyString(), any());
    }
}
