package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.repository.ChatConversationRepository;
import com.tom.payment.routinemanager.service.BuddyPrompt;
import com.tom.payment.routinemanager.service.chat.ChatContext;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Flow: one Buddy conversation per user, from any page (F022 US1, US2). Today is Wednesday 2026-11-18
 * (test clock). Tool actions are in BuddyActionsComponentTest.
 */
class BuddyChatComponentTest extends BaseComponentTest {

    private static final LocalDate FRIDAY = LocalDate.of(2026, 11, 20);
    private static final LocalDate TUESDAY = LocalDate.of(2026, 11, 17);

    @Autowired
    private ChatConversationRepository conversationRepository;

    // ---------- US1: one conversation ----------

    @Test
    void messagesFromEveryPageShareOneConversation() throws Exception {
        TestUser user = newUser("buddy");
        JsonNode first = read(sendBuddy(user, "m1", todayPage(clock.today())).andExpect(status().isOk()));
        assertTrue(first.get("reply").asText().contains("m1"));
        assertTrue(first.get("goalProposal").isNull());
        assertEquals(0, first.get("changes").size());
        sendBuddy(user, "m2", PERSONAL_TARGET_PAGE).andExpect(status().isOk());
        sendBuddy(user, "m3", OTHER_PAGE).andExpect(status().isOk());

        JsonNode messages = buddyHistory(user).get("messages");
        assertEquals(6, messages.size());
        for (int i = 0; i < 6; i++) {
            assertEquals(i + 1, messages.get(i).get("seq").asLong());
            assertEquals(i % 2 == 0 ? "user" : "assistant", messages.get(i).get("role").asText());
        }
        assertEquals("m1", messages.get(0).get("content").asText());
        assertEquals("m3", messages.get(4).get("content").asText());
        assertFalse(messages.get(0).has("page"), "the page label is never returned");
        assertEquals(1, conversationRepository.findAll().stream().filter(c -> c.getUser().getId().equals(user.id())).count());
    }

    @Test
    void historyPagesBackwardsWithoutGapsOrDuplicates() throws Exception {
        TestUser user = newUser("buddy");
        for (int i = 1; i <= 15; i++) {
            sendBuddy(user, "q" + i, OTHER_PAGE).andExpect(status().isOk());
        }
        String url = "/api/v1/users/" + user.id() + "/buddy/messages";

        JsonNode newest = buddyHistory(user);
        assertEquals(20, newest.get("messages").size());
        assertEquals(11, newest.get("messages").get(0).get("seq").asLong());
        assertTrue(newest.get("hasMore").asBoolean());
        assertEquals(11, newest.get("nextBefore").asLong());

        JsonNode older = read(mvc.perform(as(user, get(url).param("before", "11"))).andExpect(status().isOk()));
        assertEquals(10, older.get("messages").size());
        assertEquals(1, older.get("messages").get(0).get("seq").asLong());
        assertFalse(older.get("hasMore").asBoolean());

        JsonNode small = read(mvc.perform(as(user, get(url).param("before", "11").param("limit", "5"))).andExpect(status().isOk()));
        assertEquals(5, small.get("messages").size());
        assertEquals(6, small.get("messages").get(0).get("seq").asLong());
    }

    @Test
    void historyBeforeAnyMessageIsEmptyAndCreatesNothing() throws Exception {
        TestUser user = newUser("buddy");
        JsonNode page = buddyHistory(user);
        assertEquals(0, page.get("messages").size());
        assertFalse(page.get("hasMore").asBoolean());
        assertTrue(page.get("nextBefore").isNull());
        assertTrue(conversationRepository.findByUser_Id(user.id()).isEmpty());
    }

    @Test
    void anotherUsersMessagesAreNotShown() throws Exception {
        TestUser a = newUser("buddy");
        TestUser b = newUser("buddy");
        sendBuddy(a, "secret of A", OTHER_PAGE).andExpect(status().isOk());
        assertEquals(0, buddyHistory(b).get("messages").size());
    }

    @Test
    void refusals() throws Exception {
        TestUser user = newUser("buddy");
        TestUser other = newUser("buddy");
        String url = "/api/v1/users/" + user.id() + "/buddy/messages";

        mvc.perform(post(url).contentType("application/json").content("{}")).andExpect(error(HttpStatus.UNAUTHORIZED));
        mvc.perform(get(url)).andExpect(error(HttpStatus.UNAUTHORIZED));
        sendBuddy(other, "hi", OTHER_PAGE); // other's own route works
        mvc.perform(as(other, post(url), Map.of("message", "hi", "page", OTHER_PAGE))).andExpect(error(HttpStatus.FORBIDDEN));
        mvc.perform(as(other, get(url))).andExpect(error(HttpStatus.FORBIDDEN));
        mvc.perform(as(user, post("/api/v1/users/" + UUID.randomUUID() + "/buddy/messages"),
                Map.of("message", "hi", "page", OTHER_PAGE))).andExpect(error(HttpStatus.NOT_FOUND));

        sendBuddy(user, "   ", OTHER_PAGE).andExpect(error(HttpStatus.BAD_REQUEST))
                .andExpect(jsonPath("$.message").value("message must not be blank"));
        sendBuddy(user, "x".repeat(2001), OTHER_PAGE).andExpect(error(HttpStatus.BAD_REQUEST))
                .andExpect(jsonPath("$.message").value("message must be at most 2000 characters"));
        sendBuddy(user, "x".repeat(2000), OTHER_PAGE).andExpect(status().isOk());
        assertEquals(2, buddyHistory(user).get("messages").size());
    }

    @Test
    void aiFailureWithNoChangeIs503AndNothingIsStored() throws Exception {
        TestUser user = newUser("buddy");
        doThrow(new RuntimeException("provider down")).when(buddyAi).chat(any(), any(), anyString(), any());

        sendBuddy(user, "will fail", OTHER_PAGE).andExpect(error(HttpStatus.SERVICE_UNAVAILABLE))
                .andExpect(jsonPath("$.message").value("Buddy is unavailable right now"));
        assertEquals(0, buddyHistory(user).get("messages").size());
    }

    // ---------- US2: page in view ----------

    @Test
    void pageErrors() throws Exception {
        TestUser user = newUser("buddy");
        String url = "/api/v1/users/" + user.id() + "/buddy/messages";
        mvc.perform(as(user, post(url), Map.of("message", "hi"))).andExpect(error(HttpStatus.BAD_REQUEST))
                .andExpect(jsonPath("$.message").value("page is required"));
        mvc.perform(as(user, post(url), Map.of("message", "hi", "page", Map.of("kind", "NOWHERE"))))
                .andExpect(error(HttpStatus.BAD_REQUEST));
        sendBuddy(user, "hi", Map.of("kind", "TODAY")).andExpect(error(HttpStatus.BAD_REQUEST))
                .andExpect(jsonPath("$.message").value("page.date is required"));
        sendBuddy(user, "hi", Map.of("kind", "DEFAULT_ROUTINE")).andExpect(error(HttpStatus.BAD_REQUEST))
                .andExpect(jsonPath("$.message").value("page.routineId is required"));
        sendBuddy(user, "hi", reflectionPage(clock.today().plusDays(1))).andExpect(error(HttpStatus.BAD_REQUEST))
                .andExpect(jsonPath("$.message").value("You can reflect once the day has happened"));
        sendBuddy(user, "hi", reflectionPage(clock.today())).andExpect(status().isOk());

        String othersRoutine = routineId(newUser("buddy"));
        sendBuddy(user, "hi", routinePage(othersRoutine)).andExpect(error(HttpStatus.NOT_FOUND))
                .andExpect(jsonPath("$.message").value("Default routine not found"));
    }

    @Test
    void buddyGetsTheSavedDataOfThePageInView() throws Exception {
        TestUser user = newUser("buddy");
        String planId = read(mvc.perform(as(user, post("/api/routine-manager/daily-routine/" + user.id())
                .param("date", FRIDAY.toString()))).andExpect(status().isOk())).get("id").asText();
        mvc.perform(as(user, post("/api/routine-manager/daily-routine/" + planId + "/tasks"),
                List.of(Map.of("name", "Gym", "startTime", "07:00", "durationMinutes", 30)))).andExpect(status().isOk());
        mvc.perform(as(user, post("/api/routine-manager/daily-reflection/" + user.id() + "/" + TUESDAY))).andExpect(status().isOk());
        String weekend = read(mvc.perform(as(user, get("/api/v1/default-routine/users/" + user.id()).param("type", "WEEKEND")))
                .andExpect(status().isOk())).get("id").asText();
        addRoutineTasks(user, weekend, "Long walk", "09:00");

        String rest = null;
        for (JsonNode c : read(mvc.perform(as(user, get("/api/v1/users/" + user.id() + "/task-categories"))).andExpect(status().isOk()))) {
            if (c.get("name").asText().equals("Rest & Leisure")) {
                rest = c.get("id").asText();
            }
        }
        mvc.perform(as(user, post("/api/routine-manager/daily-routine/" + user.id() + "/" + FRIDAY + "/task-changes"),
                Map.of("create", List.of(Map.of("name", "Nap", "startTime", "13:00", "durationMinutes", 30, "categoryId", rest)))))
                .andExpect(status().isOk());
        mvc.perform(as(user, post("/api/v1/default-routine/users/" + user.id() + "/task-changes").param("type", "WEEKEND"),
                Map.of("create", List.of(Map.of("name", "Tea", "startTime", "15:00", "durationMinutes", 30, "categoryId", rest)))))
                .andExpect(status().isOk());

        String today = prompt(user, todayPage(FRIDAY));
        assertTrue(today.contains("Page in view: Today") && today.contains("Gym"));
        assertTrue(today.contains("\"category\":\"Rest & Leisure\""), "Today task lines carry the category name");
        assertTrue(today.contains("ask one short question"));
        assertTrue(today.contains("at most 3 sentences"), "Today uses the day-to-day length rule");

        String reflection = prompt(user, reflectionPage(TUESDAY));
        assertTrue(reflection.contains("Page in view: Reflection") && reflection.contains(TUESDAY.toString()));
        assertFalse(reflection.contains("at most 3 sentences"), "other pages use the deep length rule");

        assertTrue(prompt(user, reflectionPage(TUESDAY.minusDays(1))).contains("Page in view: Reflection"));

        String routine = prompt(user, routinePage(weekend));
        assertTrue(routine.contains("Page in view: Default routine") && routine.contains("Long walk") && routine.contains(weekend));
        assertTrue(routine.contains("\"category\":\"Rest & Leisure\""), "Default routine task lines carry the category name");

        assertTrue(prompt(user, PERSONAL_TARGET_PAGE).contains("Page in view: Personal Setting"));
        assertTrue(prompt(user, OTHER_PAGE).contains("Page in view: a page with no plan data"));
    }

    @Test
    void replayedHistoryNamesThePageEachMessageWasSentFrom() throws Exception {
        TestUser user = newUser("buddy");
        sendBuddy(user, "gym on Friday", todayPage(FRIDAY)).andExpect(status().isOk());
        sendBuddy(user, "move it to 7", reflectionPage(TUESDAY)).andExpect(status().isOk());

        ArgumentCaptor<ChatContext> context = ArgumentCaptor.forClass(ChatContext.class);
        verify(buddyAi, atLeastOnce()).chat(any(), context.capture(), anyString(), any());
        List<ChatContext> all = context.getAllValues();
        assertEquals("[Today 2026-11-20] gym on Friday", all.get(all.size() - 1).recentMessages().get(0).getText());
        assertEquals("gym on Friday", buddyHistory(user).get("messages").get(0).get("content").asText());
    }

    private String prompt(TestUser user, Map<String, Object> page) throws Exception {
        ResultActions sent = sendBuddy(user, "hello", page);
        sent.andExpect(status().isOk());
        ArgumentCaptor<BuddyPrompt> captor = ArgumentCaptor.forClass(BuddyPrompt.class);
        verify(buddyAi, atLeastOnce()).chat(captor.capture(), any(), anyString(), any());
        List<BuddyPrompt> all = captor.getAllValues();
        return all.get(all.size() - 1).systemText();
    }
}
