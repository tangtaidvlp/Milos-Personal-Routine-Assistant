package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.model.AppEvent;
import com.tom.payment.routinemanager.model.AppEventKind;
import com.tom.payment.routinemanager.model.NoticedItem;
import com.tom.payment.routinemanager.model.NoticedKind;
import com.tom.payment.routinemanager.model.NoticedStatus;
import com.tom.payment.routinemanager.repository.AppEventRepository;
import com.tom.payment.routinemanager.repository.NoticedItemRepository;
import com.tom.payment.routinemanager.repository.UserRepository;
import com.tom.payment.routinemanager.service.BuddyPrompt;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Flow: once per local day Buddy checks the last two weeks and keeps "noticed" items; the user sees them
 * and clears them (F021). The check is triggered through the cron support endpoint. Pattern and lifecycle
 * rules are in unit/NoticedPatternRulesTest and unit/NoticedItemRulesTest.
 */
class NoticedItemsComponentTest extends BaseComponentTest {

    private static final LocalDate DAY1 = LocalDate.of(2026, 11, 11);   // a week before the test clock's 18th

    @Autowired private NoticedItemRepository noticedRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private AppEventRepository appEvents;

    // ---------- the daily check ----------

    @Test
    void theCheckFindsADropOnceADayAndDropsTheItemWhenTheHabitReturns() throws Exception {
        TestUser user = userWithWeek(Set.of(0, 2, 4));   // "Run 6:00" left undone on days 0, 2, 4 of 7
        LocalDate today = DAY1.plusDays(7);
        clock.setToday(today);

        check(user);
        List<NoticedItem> items = noticedRepository.findByUserId(user.id());
        NoticedItem drop = only(items, NoticedKind.REPEATED_DROP);
        assertEquals(today, drop.getNoticedOn());
        assertEquals("Run 6:00", drop.getSubjectName());
        assertTrue(drop.getText().contains("\"Run 6:00\""));
        assertEquals(NoticedKind.ALWAYS_DONE, only(items, NoticedKind.ALWAYS_DONE).getKind());
        assertEquals(today, userRepository.findById(user.id()).orElseThrow().getNoticedCheckedOn());

        List<UUID> ids = noticedRepository.findByUserId(user.id()).stream().map(NoticedItem::getId).sorted().toList();
        check(user);                                           // same day: nothing runs again
        assertEquals(ids, noticedRepository.findByUserId(user.id()).stream().map(NoticedItem::getId).sorted().toList());
        assertEquals(today, userRepository.findById(user.id()).orElseThrow().getNoticedCheckedOn());

        // A week where "Run 6:00" is done 6 of 7 days: the item is gone (US2-2).
        for (int i = 0; i < 7; i++) {
            LocalDate day = today.plusDays(i);
            clock.setToday(day);
            completeTask(user, day, "Read");
            if (i != 3) {
                completeTask(user, day, "Run 6:00");
            }
        }
        clock.setToday(today.plusDays(7));
        check(user);
        assertTrue(noticedRepository.findByUserId(user.id()).stream().noneMatch(n -> n.getKind() == NoticedKind.REPEATED_DROP));
    }

    @Test
    void twoDaysWithoutAPlanAreNoticedAndANewUserHasNothing() throws Exception {
        clock.setToday(DAY1);
        TestUser user = newUser("noticed");
        clock.setToday(DAY1.plusDays(2));                  // two finished days, no plan opened

        check(user);
        assertEquals(NoticedKind.NO_PLAN_DAYS, only(noticedRepository.findByUserId(user.id()), NoticedKind.NO_PLAN_DAYS).getKind());

        clock.reset();
        TestUser fresh = newUser("noticed");
        check(fresh);
        assertTrue(noticedRepository.findByUserId(fresh.id()).isEmpty());
        assertEquals(clock.today(), userRepository.findById(fresh.id()).orElseThrow().getNoticedCheckedOn());
    }

    @Test
    void eachUserIsCheckedOnTheirOwnLocalDay() throws Exception {
        TestUser ahead = newUser("noticed");
        TestUser unset = newUser("noticed");
        mvc.perform(as(ahead, put("/api/v1/users/" + ahead.id() + "/time-zone"), Map.of("timeZone", "Pacific/Kiritimati")))
                .andExpect(status().isNoContent());
        clock.setInstant(Instant.parse("2026-11-18T12:00:00Z"));   // the 19th at Kiritimati

        check(ahead);

        assertEquals(LocalDate.of(2026, 11, 19), userRepository.findById(ahead.id()).orElseThrow().getNoticedCheckedOn());
        assertEquals(clock.today(), userRepository.findById(unset.id()).orElseThrow().getNoticedCheckedOn());
    }

    // ---------- seeing and clearing ----------

    @Test
    void activeItemsAreListedNewestFirstAndClearedOnesAreHidden() throws Exception {
        TestUser user = newUser("noticed");
        LocalDate today = clock.today();
        seed(user, "old", NoticedStatus.ACTIVE, "A", today.minusDays(3));
        seed(user, "new", NoticedStatus.ACTIVE, "B", today);
        seed(user, "hidden", NoticedStatus.CLEARED, "C", today.minusDays(1));

        JsonNode items = list(user).get("items");
        assertEquals(2, items.size());
        assertEquals("new", items.get(0).get("text").asText());
        assertEquals(today.toString(), items.get(0).get("noticedOn").asText());
        assertEquals("REPEATED_DROP", items.get(0).get("kind").asText());
        assertEquals(Set.of("id", "kind", "text", "noticedOn"), fieldNames(items.get(0)));
        assertEquals("old", items.get(1).get("text").asText());
    }

    @Test
    void clearingOneHidesItFromTheViewAndFromBuddy() throws Exception {
        TestUser user = newUser("noticed");
        TestUser other = newUser("noticed");
        NoticedItem mine = seed(user, "Run is often skipped", NoticedStatus.ACTIVE, "A", clock.today());
        NoticedItem second = seed(user, "Read is steady", NoticedStatus.ACTIVE, "B", clock.today());

        assertTrue(chatPrompt(user).systemText().contains("Run is often skipped"));

        mvc.perform(as(user, delete(path(user) + "/" + mine.getId()))).andExpect(status().isNoContent());
        mvc.perform(as(user, delete(path(user) + "/" + mine.getId()))).andExpect(status().isNoContent());   // again: no change
        assertEquals(1, list(user).get("items").size());
        assertFalse(chatPrompt(user).systemText().contains("Run is often skipped"));
        NoticedItem stored = noticedRepository.findById(mine.getId()).orElseThrow();
        assertEquals(NoticedStatus.CLEARED, stored.getStatus());
        assertEquals(clock.today(), stored.getClearedOn());

        mvc.perform(as(other, delete(path(other) + "/" + second.getId()))).andExpect(error(HttpStatus.NOT_FOUND));
        mvc.perform(as(user, delete(path(user) + "/" + UUID.randomUUID()))).andExpect(error(HttpStatus.NOT_FOUND));
        mvc.perform(as(user, delete(path(user) + "/not-a-uuid"))).andExpect(error(HttpStatus.BAD_REQUEST));
        assertEquals("Noticed item not found", read(mvc.perform(as(other, delete(path(other) + "/" + second.getId())))
                .andExpect(error(HttpStatus.NOT_FOUND))).get("message").asText());

        mvc.perform(as(user, delete(path(user)))).andExpect(status().isNoContent());
        assertTrue(list(user).get("items").isEmpty());
        mvc.perform(as(user, delete(path(user)))).andExpect(status().isNoContent());   // none left: still 204
    }

    @Test
    void aClearedItemStaysGoneUntilNewEvidenceAfterTheClear() throws Exception {
        TestUser user = userWithWeek(Set.of(0, 1, 2));    // "Run 6:00" dropped on the first 3 days
        LocalDate today = DAY1.plusDays(7);
        clock.setToday(today);
        check(user);
        JsonNode item = null; // items found on the same day come in no fixed order
        for (JsonNode candidate : list(user).get("items")) {
            if ("REPEATED_DROP".equals(candidate.get("kind").asText())) {
                item = candidate;
            }
        }
        assertTrue(item != null, "a repeated-drop item");
        mvc.perform(as(user, delete(path(user) + "/" + item.get("id").asText()))).andExpect(status().isNoContent());

        // A week of habits kept, with the check every day: the item never returns (SC-005).
        for (int i = 0; i < 7; i++) {
            LocalDate day = today.plusDays(i);
            clock.setToday(day);
            completeTask(user, day, "Run 6:00");
            completeTask(user, day, "Read");
            clock.setToday(day.plusDays(1));
            check(user);
            assertFalse(hasDrop(list(user)));
        }

        // 3 new drops after the clear: it returns (US3-2).
        TestUser again = userWithWeek(Set.of(0, 1, 2));
        clock.setToday(today);
        check(again);
        mvc.perform(as(again, delete(path(again)))).andExpect(status().isNoContent());
        for (int i = 0; i < 4; i++) {
            LocalDate day = today.plusDays(i);
            clock.setToday(day);
            completeTask(again, day, "Read");
            dropTask(again, day, "Run 6:00");
        }
        clock.setToday(today.plusDays(4));
        check(again);
        assertTrue(hasDrop(list(again)));
    }

    @Test
    void accessIsRefusedForOtherUsersUnknownUsersAndNoToken() throws Exception {
        TestUser user = newUser("noticed");
        TestUser other = newUser("noticed");
        UUID item = seed(user, "text", NoticedStatus.ACTIVE, "A", clock.today()).getId();

        mvc.perform(as(other, get(path(user)))).andExpect(error(HttpStatus.FORBIDDEN));
        mvc.perform(as(other, delete(path(user) + "/" + item))).andExpect(error(HttpStatus.FORBIDDEN));
        mvc.perform(as(other, delete(path(user)))).andExpect(error(HttpStatus.FORBIDDEN));
        mvc.perform(as(user, get("/api/v1/users/" + UUID.randomUUID() + "/noticed-items"))).andExpect(error(HttpStatus.NOT_FOUND));
        mvc.perform(get(path(user))).andExpect(error(HttpStatus.UNAUTHORIZED));
        assertEquals(NoticedStatus.ACTIVE, noticedRepository.findById(item).orElseThrow().getStatus());
    }

    @Test
    void undoingBuddyThreeTimesInAWeekIsNoticedOnce() throws Exception {
        TestUser user = userWithWeek(Set.of());
        LocalDate today = DAY1.plusDays(7);
        clock.setToday(today);
        undo(user, 2);
        check(user);
        assertTrue(noticedRepository.findByUserId(user.id()).stream().noneMatch(n -> n.getKind() == NoticedKind.BUDDY_UNDONE));

        clock.setToday(today.plusDays(1));   // the check runs once per local day
        undo(user, 1);
        check(user);
        NoticedItem item = only(noticedRepository.findByUserId(user.id()), NoticedKind.BUDDY_UNDONE);
        assertEquals("I'll ask before changing your plan.", item.getText());
        assertEquals("ALL", item.getSubjectKey());
    }

    // ---------- helpers ----------

    private void check(TestUser caller) throws Exception {
        mvc.perform(as(caller, post("/api/support/cron/noticed-check"))).andExpect(status().isOk());
    }

    /**
     * A user created on DAY1 with "Run 6:00" and "Read" in the routine, who has lived 7 days: "Read" is always
     * done, "Run 6:00" is done except on the given day indexes. The clock is left on DAY1 + 6.
     */
    private TestUser userWithWeek(Set<Integer> runUndone) throws Exception {
        clock.setToday(DAY1);
        TestUser user = newUser("noticed");
        addRoutineTasks(user, routineId(user), "Run 6:00", "06:00", "Read", "21:00");
        for (int i = 0; i < 7; i++) {
            LocalDate day = DAY1.plusDays(i);
            clock.setToday(day);
            completeTask(user, day, "Read");
            if (runUndone.contains(i)) {
                dropTask(user, day, "Run 6:00");
            } else {
                completeTask(user, day, "Run 6:00");
            }
        }
        return user;
    }

    private void undo(TestUser user, int times) {
        for (int i = 0; i < times; i++) {
            AppEvent event = new AppEvent();
            event.setUserId(user.id());
            event.setKind(AppEventKind.BUDDY_UNDONE);
            event.setOccurredAt(clock.instant());
            event.setLocalDate(clock.today());
            event.setLocalTime(LocalTime.of(9, 0));
            appEvents.save(event);
        }
    }

    private NoticedItem seed(TestUser user, String text, NoticedStatus status, String key, LocalDate noticedOn) {
        NoticedItem item = new NoticedItem();
        item.setUserId(user.id());
        item.setKind(NoticedKind.REPEATED_DROP);
        item.setSubjectKey(key);
        item.setText(text);
        item.setStatus(status);
        item.setNoticedOn(noticedOn);
        item.setClearedOn(status == NoticedStatus.CLEARED ? noticedOn : null);
        return noticedRepository.save(item);
    }

    private static NoticedItem only(List<NoticedItem> items, NoticedKind kind) {
        List<NoticedItem> found = items.stream().filter(n -> n.getKind() == kind).toList();
        assertEquals(1, found.size(), "items of kind " + kind);
        return found.get(0);
    }

    private static String path(TestUser user) {
        return "/api/v1/users/" + user.id() + "/noticed-items";
    }

    private JsonNode list(TestUser user) throws Exception {
        return read(mvc.perform(as(user, get(path(user)))).andExpect(status().isOk()));
    }

    private static boolean hasDrop(JsonNode view) {
        for (JsonNode item : view.get("items")) {
            if ("REPEATED_DROP".equals(item.get("kind").asText())) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> fieldNames(JsonNode node) {
        return java.util.stream.StreamSupport.stream(java.util.Spliterators.spliteratorUnknownSize(node.fieldNames(), 0), false)
                .collect(Collectors.toSet());
    }

    private BuddyPrompt chatPrompt(TestUser user) throws Exception {
        sendBuddy(user, "hi", PERSONAL_TARGET_PAGE).andExpect(status().isOk());
        ArgumentCaptor<BuddyPrompt> captor = ArgumentCaptor.forClass(BuddyPrompt.class);
        verify(buddyAi, atLeastOnce()).chat(captor.capture(), any(), anyString(), any());
        return captor.getAllValues().get(captor.getAllValues().size() - 1);
    }
}
