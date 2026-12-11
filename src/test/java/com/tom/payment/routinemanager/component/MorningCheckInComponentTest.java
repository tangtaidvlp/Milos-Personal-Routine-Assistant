package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.funcs.BuddyTone;
import com.tom.payment.routinemanager.funcs.BuddyTonePrompt;
import com.tom.payment.routinemanager.model.BuddyCheckIn;
import com.tom.payment.routinemanager.model.CheckInStatus;
import com.tom.payment.routinemanager.service.BuddyPrompt;
import com.tom.payment.routinemanager.service.chat.ChatContext;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Flow: Buddy greets once on the first visit of the user's local day (F023). The model is the
 * {@code buddyAi} spy; the mock returns empty text, so the fixed template is posted unless a test says
 * otherwise. Today is Wednesday 2026-11-18 (test clock); the user's plan was made yesterday.
 */
class MorningCheckInComponentTest extends BaseComponentTest {

    private static final int PER_MINUTE = 20; // application-test.yml

    // ---------- US1: one check-in per day ----------

    @Test
    void firstVisitPostsOneCheckInNamingTheDropsAndPraisingTheDone() throws Exception {
        TestUser user = userWithYesterday();

        JsonNode result = checkIn(user);

        assertTrue(result.get("posted").asBoolean());
        JsonNode message = result.get("message");
        assertEquals("assistant", message.get("role").asText());
        String text = message.get("content").asText();
        assertTrue(text.contains("\"Run\"") && text.contains("\"Gym\""), text);
        assertTrue(text.contains("Nice work yesterday on \"Read\""), text);
        assertTrue(text.contains("\"Run\" at 06:00"), text);
        JsonNode history = buddyHistory(user).get("messages");
        assertEquals(1, history.size());
        assertEquals(text, history.get(0).get("content").asText());
        assertEquals(CheckInStatus.POSTED, checkInRow(user, clock.today()).orElseThrow().getStatus());

        JsonNode again = checkIn(user);
        assertFalse(again.get("posted").asBoolean());
        assertTrue(again.get("message").isNull());
        verify(buddyAi, times(1)).checkIn(any(), anyString());
        assertEquals(1, buddyHistory(user).get("messages").size());
    }

    @Test
    void anAcceptedTextFromBuddyIsStoredAsIs() throws Exception {
        TestUser user = userWithYesterday();
        String reply = "Good morning! Run and Gym can have another go today, and Read was great.";
        doReturn(reply).when(buddyAi).checkIn(any(), anyString());

        assertEquals(reply, checkIn(user).at("/message/content").asText());
    }

    @Test
    void aRefusedTextIsReplacedByTheTemplate() throws Exception {
        for (String refused : List.of(
                "Run and Gym failed yesterday.",
                "One. Two. Three. Four. Five. Six. Run Gym.",
                "Good morning! Run did not fit yesterday.")) {
            TestUser user = userWithYesterday();
            doReturn(refused).when(buddyAi).checkIn(any(), anyString());

            String text = checkIn(user).at("/message/content").asText();

            assertNotEquals(refused, text);
            assertTrue(text.contains("\"Run\" and \"Gym\" didn't fit yesterday"), text);
        }
    }

    @Test
    void theCheckInGetsTheUsersToneAndTimeOfDay() throws Exception {
        TestUser user = userWithYesterday();
        mvc.perform(as(user, patch("/api/v1/users/" + user.id() + "/settings"), Map.of("buddyTone", "STOIC")))
                .andExpect(status().isOk());

        checkIn(user, "19:30");

        ArgumentCaptor<BuddyPrompt> prompt = ArgumentCaptor.forClass(BuddyPrompt.class);
        ArgumentCaptor<String> brief = ArgumentCaptor.forClass(String.class);
        verify(buddyAi).checkIn(prompt.capture(), brief.capture());
        String system = prompt.getValue().systemText();
        assertTrue(system.contains("It is evening for the user"), system);
        assertTrue(system.contains(BuddyTonePrompt.format(BuddyTone.STOIC)), system);
        assertTrue(brief.getValue().contains("Kind: DAILY"), brief.getValue());
        assertTrue(brief.getValue().contains("\"yesterdayDropped\":[\"Run\",\"Gym\"]")
                || brief.getValue().contains("\"yesterdayDropped\":[\"Gym\",\"Run\"]"), brief.getValue());
    }

    @Test
    void theUserCanReplyToTheCheckInAndBuddyRemembersIt() throws Exception {
        TestUser user = userWithYesterday();
        String text = checkIn(user).at("/message/content").asText();

        sendBuddy(user, "thanks", todayPage(clock.today())).andExpect(status().isOk());

        ArgumentCaptor<ChatContext> context = ArgumentCaptor.forClass(ChatContext.class);
        verify(buddyAi).chat(any(), context.capture(), anyString(), any());
        assertEquals(text, context.getValue().recentMessages().get(0).getText());
        assertEquals(3, buddyHistory(user).get("messages").size());
    }

    @Test
    void theDayIsTheUsersLocalDay() throws Exception {
        TestUser user = newUser("checkin");
        mvc.perform(as(user, put("/api/v1/users/" + user.id() + "/time-zone"), Map.of("timeZone", "Asia/Ho_Chi_Minh")))
                .andExpect(status().isNoContent());
        clock.setInstant(Instant.parse("2026-11-18T18:00:00Z")); // 01:00 on the 19th in Ho Chi Minh City

        assertTrue(checkIn(user).get("posted").asBoolean());

        assertTrue(checkInRow(user, LocalDate.of(2026, 11, 19)).isPresent());
        assertTrue(checkInRow(user, LocalDate.of(2026, 11, 18)).isEmpty());
    }

    @Test
    void theGuardRefusesEveryoneButTheUser() throws Exception {
        TestUser user = newUser("checkin");
        TestUser other = newUser("checkin");
        String url = "/api/v1/users/" + user.id() + "/buddy/check-in";

        mvc.perform(post(url)).andExpect(error(HttpStatus.UNAUTHORIZED));
        mvc.perform(as(other, post(url))).andExpect(error(HttpStatus.FORBIDDEN));
        mvc.perform(as(user, post("/api/v1/users/" + UUID.randomUUID() + "/buddy/check-in"))).andExpect(error(HttpStatus.NOT_FOUND));
        verify(buddyAi, never()).checkIn(any(), anyString());
    }

    @Test
    void eightDevicesAtOnceGetExactlyOneCheckIn() throws Exception {
        TestUser user = userWithYesterday();
        doAnswer(inv -> {
            Thread.sleep(200);
            return "";
        }).when(buddyAi).checkIn(any(), anyString());

        int devices = 8;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(devices);
        int posted = 0;
        try {
            List<Future<JsonNode>> results = new ArrayList<>();
            for (int i = 0; i < devices; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return checkIn(user);
                }));
            }
            start.countDown();
            for (Future<JsonNode> result : results) {
                posted += result.get().get("posted").asBoolean() ? 1 : 0;
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, posted);
        assertEquals(CheckInStatus.POSTED, checkInRow(user, clock.today()).orElseThrow().getStatus());
        assertEquals(1, buddyHistory(user).get("messages").size());
        verify(buddyAi, times(1)).checkIn(any(), anyString());
    }

    // ---------- failure, retry and limits ----------

    @Test
    void aFailureIsSilentAndTheNextVisitRetries() throws Exception {
        TestUser user = userWithYesterday();
        doThrow(new RuntimeException("provider down")).doCallRealMethod().when(buddyAi).checkIn(any(), anyString());

        JsonNode failed = checkIn(user);

        assertFalse(failed.get("posted").asBoolean());
        assertTrue(failed.get("message").isNull());
        assertEquals(0, buddyHistory(user).get("messages").size());
        BuddyCheckIn row = checkInRow(user, clock.today()).orElseThrow();
        assertEquals(CheckInStatus.FAILED, row.getStatus());
        assertEquals(1, row.getAttempts());

        assertTrue(checkIn(user).get("posted").asBoolean());
        assertEquals(CheckInStatus.POSTED, checkInRow(user, clock.today()).orElseThrow().getStatus());
        assertEquals(2, checkInRow(user, clock.today()).orElseThrow().getAttempts());
    }

    @Test
    void afterThreeFailuresTheDayMakesNoMoreAiCalls() throws Exception {
        TestUser user = userWithYesterday();
        doThrow(new RuntimeException("provider down")).when(buddyAi).checkIn(any(), anyString());

        for (int i = 0; i < 4; i++) {
            assertFalse(checkIn(user).get("posted").asBoolean());
        }

        verify(buddyAi, times(3)).checkIn(any(), anyString());
        assertEquals(3, checkInRow(user, clock.today()).orElseThrow().getAttempts());
    }

    @Test
    void aFreshClaimBlocksAndAStaleOneIsTakenOver() throws Exception {
        TestUser user = userWithYesterday();
        seedCheckIn(user, clock.today(), CheckInStatus.PENDING, 1, clock.instant());

        assertFalse(checkIn(user).get("posted").asBoolean());
        verify(buddyAi, never()).checkIn(any(), anyString());

        clock.advance(Duration.ofMinutes(3));
        assertTrue(checkIn(user).get("posted").asBoolean());
        assertEquals(2, checkInRow(user, clock.today()).orElseThrow().getAttempts());
    }

    @Test
    void aCheckInIsNotCountedInTheMessageLimits() throws Exception {
        TestUser first = userWithYesterday();
        for (int i = 0; i < PER_MINUTE; i++) {
            sendBuddy(first, "m" + i, OTHER_PAGE).andExpect(status().isOk());
        }
        sendBuddy(first, "one too many", OTHER_PAGE).andExpect(error(HttpStatus.TOO_MANY_REQUESTS));
        assertTrue(checkIn(first).get("posted").asBoolean(), "posts although the message limit is used up");

        TestUser second = userWithYesterday();
        assertTrue(checkIn(second).get("posted").asBoolean());
        for (int i = 0; i < PER_MINUTE; i++) {
            sendBuddy(second, "m" + i, OTHER_PAGE).andExpect(status().isOk());
        }
        sendBuddy(second, "one too many", OTHER_PAGE).andExpect(error(HttpStatus.TOO_MANY_REQUESTS));
    }

    // ---------- US3: the setting ----------

    @Test
    void switchedOffThereIsNoCheckInAndNoAiCallUntilSwitchedOn() throws Exception {
        TestUser user = userWithYesterday();
        setCheckIn(user, false);

        assertFalse(checkIn(user).get("posted").asBoolean());

        BuddyCheckIn row = checkInRow(user, clock.today()).orElseThrow();
        assertEquals(CheckInStatus.SKIPPED, row.getStatus());
        assertEquals(0, row.getAttempts());
        verify(buddyAi, never()).checkIn(any(), anyString());
        assertEquals(0, buddyHistory(user).get("messages").size());

        setCheckIn(user, true);
        clock.setToday(clock.today().plusDays(1));
        assertTrue(checkIn(user).get("posted").asBoolean());
    }

    // ---------- US4: kinds ----------

    @Test
    void backAfterABreakGetsOneWelcomeBackLineAndNoMissedDays() throws Exception {
        LocalDate first = LocalDate.of(2026, 11, 10);
        clock.setToday(first);
        TestUser user = newUser("checkin");
        addRoutineTasks(user, routineId(user), "Run", "06:00");
        clock.setToday(first.plusDays(1));
        assertTrue(checkIn(user).get("posted").asBoolean());
        for (int i = 1; i <= 3; i++) {
            clock.setToday(first.plusDays(i));
            openDay(user, clock.today());
            dropTask(user, clock.today(), "Run");   // planned, marked not done
        }
        clock.setToday(first.plusDays(5));

        String text = checkIn(user).at("/message/content").asText();

        ArgumentCaptor<String> brief = ArgumentCaptor.forClass(String.class);
        verify(buddyAi, times(2)).checkIn(any(), brief.capture());
        String returning = brief.getAllValues().get(1);
        assertTrue(returning.contains("Kind: RETURNING"), returning);
        assertFalse(returning.contains("yesterdayDropped"), returning);
        assertTrue(text.startsWith("Welcome back"), text);
        assertFalse(text.contains("\"Run\" didn't"), text);
    }

    @Test
    void aSkippedDayCountsAsAVisit() throws Exception {
        LocalDate first = LocalDate.of(2026, 11, 10);
        clock.setToday(first);
        TestUser user = newUser("checkin");
        clock.setToday(first.plusDays(1));
        setCheckIn(user, false);
        checkIn(user);
        setCheckIn(user, true);
        clock.setToday(first.plusDays(2));

        assertTrue(checkIn(user).get("posted").asBoolean());

        ArgumentCaptor<String> brief = ArgumentCaptor.forClass(String.class);
        verify(buddyAi).checkIn(any(), brief.capture());
        assertTrue(brief.getValue().contains("Kind: DAILY"), brief.getValue());
    }

    @Test
    void aNewUserGetsAWelcomeAndNoRecap() throws Exception {
        TestUser user = newUser("checkin");

        String text = checkIn(user).at("/message/content").asText();

        ArgumentCaptor<String> brief = ArgumentCaptor.forClass(String.class);
        verify(buddyAi).checkIn(any(), brief.capture());
        assertTrue(brief.getValue().contains("Kind: NEW_USER"), brief.getValue());
        assertFalse(brief.getValue().contains("yesterday"), brief.getValue());
        assertTrue(text.startsWith("Welcome"), text);
        assertFalse(text.contains("yesterday"), text);
    }

    // ---------- helpers ----------

    /** A user whose plan of yesterday had Run and Gym not done and Read done, with today's plan made from the same routine. */
    private TestUser userWithYesterday() throws Exception {
        LocalDate today = clock.today();
        clock.setToday(today.minusDays(1));
        TestUser user = newUser("checkin");
        addRoutineTasks(user, routineId(user), "Run", "06:00", "Gym", "18:00", "Read", "21:00");
        openDay(user, clock.today());
        dropTask(user, clock.today(), "Run");
        dropTask(user, clock.today(), "Gym");
        completeTask(user, clock.today(), "Read");
        clock.setToday(today);
        openDay(user, today);
        return user;
    }

    private void setCheckIn(TestUser user, boolean on) throws Exception {
        mvc.perform(as(user, patch("/api/v1/users/" + user.id() + "/settings"), Map.of("morningCheckIn", on)))
                .andExpect(status().isOk());
    }

    private static void assertNotEquals(String unexpected, String actual) {
        assertFalse(unexpected.equals(actual), actual);
    }
}
