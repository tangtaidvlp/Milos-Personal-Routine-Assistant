package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.funcs.BuddyBaseRules;
import com.tom.payment.routinemanager.funcs.BuddyTone;
import com.tom.payment.routinemanager.funcs.ChatKind;
import com.tom.payment.routinemanager.funcs.TimeOfDay;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.ActivityKind;
import com.tom.payment.routinemanager.model.ActivityRecord;
import com.tom.payment.routinemanager.model.DailyReflection;
import com.tom.payment.routinemanager.model.NoticedItem;
import com.tom.payment.routinemanager.model.NoticedKind;
import com.tom.payment.routinemanager.model.NoticedStatus;
import com.tom.payment.routinemanager.repository.ActivityRecordRepository;
import com.tom.payment.routinemanager.repository.DailyReflectionRepository;
import com.tom.payment.routinemanager.repository.NoticedItemRepository;
import com.tom.payment.routinemanager.repository.UserRepository;
import com.tom.payment.routinemanager.service.BuddyPrompt;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Flow: every Buddy call (4 chats and the reflection note) gets the same context built from saved data:
 * rules, goals, tone, the page, recent days, notes, Buddy's changes, noticed items and time of day (F021).
 * Layout and budget rules are in unit/BuddyContextPromptTest; the prompts are read from the AI spies.
 */
class SharedContextComponentTest extends BaseComponentTest {

    private static final LocalDate DAY1 = LocalDate.of(2026, 11, 11);
    private static final String DATA = "Data (JSON): ";

    @Autowired private ActivityRecordRepository activityRepository;
    @Autowired private DailyReflectionRepository reflectionRepository;
    @Autowired private NoticedItemRepository noticedRepository;
    @Autowired private UserRepository userRepository;

    @Test
    void yesterdaysDropsReachEveryBuddyCall() throws Exception {
        clock.setToday(DAY1);
        TestUser user = newUser("shared");
        String routine = routineId(user);
        addRoutineTasks(user, routine, "Run", "06:00", "Read", "21:00");
        openDay(user, DAY1);                                  // plan created, both left undone
        LocalDate today = DAY1.plusDays(1);
        clock.setToday(today);
        mvc.perform(as(user, post("/api/routine-manager/daily-reflection/" + user.id() + "/" + today))).andExpect(status().isOk());

        List<BuddyPrompt> prompts = new ArrayList<>();
        chatDefault(user, routine, Map.of("defaultRoutine", Map.of("id", routine), "message", "what did I skip yesterday?"));
        prompts.add(planPrompt());
        chatDaily(user, today, Map.of("date", today.toString(), "message", "what did I skip yesterday?"));
        prompts.add(planPrompt());
        mvc.perform(as(user, post("/api/ai/chat/daily-reflection/" + user.id()),
                Map.of("date", today.toString(), "message", "what did I skip yesterday?"))).andExpect(status().isOk());
        prompts.add(last(reflectionChatPrompts()));
        mvc.perform(as(user, post("/api/ai/chat/personal-target/" + user.id()), Map.of("message", "what did I skip yesterday?")))
                .andExpect(status().isOk());
        prompts.add(personalTargetPrompt());
        mvc.perform(as(user, post("/api/routine-manager/daily-reflection/" + user.id() + "/" + today + "/feedback")))
                .andExpect(status().isOk());
        prompts.add(notePrompt());

        assertEquals(5, prompts.size());
        for (BuddyPrompt prompt : prompts) {
            assertEquals(user.id(), prompt.userId());
            assertTrue(prompt.systemText().startsWith(BuddyBaseRules.TEXT));
            assertTrue(prompt.systemText().contains("The user's today is " + today));
            JsonNode day = data(prompt).at("/lastDays/0");
            assertEquals(DAY1.toString(), day.get("date").asText());
            assertEquals("PLANNED", day.get("status").asText());
            assertEquals(List.of("Read", "Run"), sorted(day.get("dropped")));
        }
    }

    @Test
    void onlyRecentBuddyChangesAndNotesAndActiveNoticedItemsAreIncluded() throws Exception {
        TestUser user = newUser("shared");
        LocalDate today = clock.today();
        activityRepository.save(change(user, "Recent run", clock.instant().minus(Duration.ofDays(1))));
        activityRepository.save(change(user, "Old run", clock.instant().minus(Duration.ofDays(8))));
        for (int i = 1; i <= 4; i++) {
            note(user, today.minusDays(i), "note " + i);
        }
        noticed(user, "active item", NoticedStatus.ACTIVE, "A");
        noticed(user, "cleared item", NoticedStatus.CLEARED, "B");

        chatDaily(user, today, Map.of("date", today.toString(), "message", "hi"));
        BuddyPrompt prompt = planPrompt();
        JsonNode data = data(prompt);

        assertEquals(1, data.get("buddyChanges").size());
        assertEquals("Recent run", data.at("/buddyChanges/0/task").asText());
        assertEquals("start 06:00→07:00", data.at("/buddyChanges/0/detail").asText());
        assertEquals(3, data.get("reflectionNotes").size());
        assertEquals("note 1", data.at("/reflectionNotes/0/note").asText());
        assertFalse(prompt.systemText().contains("note 4"));
        assertEquals(1, data.get("noticed").size());
        assertEquals("active item", data.at("/noticed/0/text").asText());
        assertFalse(prompt.systemText().contains("cleared item"));
    }

    @Test
    void screenDataFromTheRequestIsNeverUsed() throws Exception {
        TestUser user = newUser("shared");
        String routine = routineId(user);
        addRoutineTasks(user, routine, "Saved task", "08:00");
        LocalDate today = clock.today();
        openDay(user, today);

        chatDaily(user, today, Map.of("date", today.toString(), "message", "hi",
                "dailyRoutine", Map.of("tasks", List.of(Map.of("name", "Fake", "startTime", "09:00")))));
        String daily = planPrompt().systemText();
        assertTrue(daily.contains("Saved task"));
        assertFalse(daily.contains("Fake"));

        chatDefault(user, routine, Map.of("message", "hi", "defaultRoutine",
                Map.of("id", routine, "tasks", List.of(Map.of("name", "Stale", "startTime", "10:00")))));
        String routineText = planPrompt().systemText();
        assertTrue(routineText.contains("Saved task"));
        assertFalse(routineText.contains("Stale"));
        assertTrue(routineText.contains("Routine id: " + routine));
    }

    @Test
    void aNewUserHasNoDaysAndGetsBalancedToneAndNoGoals() throws Exception {
        TestUser user = newUser("shared");
        chatDaily(user, clock.today(), Map.of("date", clock.today().toString(), "message", "hi"));
        BuddyPrompt prompt = planPrompt();

        assertTrue(data(prompt).get("lastDays").isEmpty());
        assertTrue(prompt.systemText().contains("\"" + BuddyTone.BALANCED.displayName() + "\""));
        assertTrue(prompt.systemText().contains("has not set any personal goals"));
        assertFalse(prompt.systemText().contains("their local time is"));
    }

    @Test
    void goalsToneAndTimeOfDayReachTheCalls() throws Exception {
        TestUser user = newUser("shared");
        mvc.perform(as(user, patch("/api/v1/users/" + user.id() + "/settings"), Map.of("buddyTone", "warm_anchor")))
                .andExpect(status().isOk());
        mvc.perform(as(user, post("/api/v1/users/" + user.id() + "/goals"), Map.of("goal", "Run a 10k by March")))
                .andExpect(status().isCreated());
        LocalDate today = clock.today();
        mvc.perform(as(user, post("/api/routine-manager/daily-reflection/" + user.id() + "/" + today))).andExpect(status().isOk());

        chatDaily(user, today, Map.of("date", today.toString(), "message", "hi", "localTime", "08:00"));
        String chat = planPrompt().systemText();
        assertTrue(chat.contains(BuddyTone.WARM_ANCHOR.styleLine()));
        assertTrue(chat.contains("Run a 10k by March"));
        assertTrue(chat.contains("proposeGoal"));
        assertTrue(chat.contains("It is " + TimeOfDay.MORNING.label() + " for the user"));
        assertTrue(chat.contains(ChatKind.DAY_TO_DAY.lengthRule()));

        mvc.perform(as(user, post("/api/routine-manager/daily-reflection/" + user.id() + "/" + today + "/feedback")
                .param("localTime", "21:00"))).andExpect(status().isOk());
        String note = notePrompt().systemText();
        assertTrue(note.contains("Run a 10k by March"));
        assertFalse(note.contains("proposeGoal"));
        assertTrue(note.contains("It is " + TimeOfDay.EVENING.label() + " for the user"));
        assertTrue(note.contains(ChatKind.DEEP.lengthRule()));
        assertFalse(note.contains(ChatKind.DAY_TO_DAY.lengthRule()));
    }

    // ---------- helpers ----------

    private void chatDaily(TestUser user, LocalDate date, Map<String, Object> body) throws Exception {
        mvc.perform(as(user, post("/api/ai/chat/daily-routine/" + user.id()), body)).andExpect(status().isOk());
    }

    private void chatDefault(TestUser user, String routine, Map<String, Object> body) throws Exception {
        mvc.perform(as(user, post("/api/ai/chat/default-routine/" + user.id()), body)).andExpect(status().isOk());
    }

    private BuddyPrompt planPrompt() {
        ArgumentCaptor<BuddyPrompt> captor = ArgumentCaptor.forClass(BuddyPrompt.class);
        verify(aiChatService, atLeastOnce()).chat(captor.capture(), any(), anyString());
        return last(captor.getAllValues());
    }

    private List<BuddyPrompt> reflectionChatPrompts() {
        ArgumentCaptor<BuddyPrompt> captor = ArgumentCaptor.forClass(BuddyPrompt.class);
        verify(reflectionAi, atLeastOnce()).chat(captor.capture(), any(), anyString());
        return captor.getAllValues();
    }

    private BuddyPrompt notePrompt() {
        ArgumentCaptor<BuddyPrompt> captor = ArgumentCaptor.forClass(BuddyPrompt.class);
        verify(reflectionAi, atLeastOnce()).feedback(captor.capture(), any());
        return last(captor.getAllValues());
    }

    private BuddyPrompt personalTargetPrompt() {
        ArgumentCaptor<BuddyPrompt> captor = ArgumentCaptor.forClass(BuddyPrompt.class);
        verify(personalTargetAi, atLeastOnce()).chat(captor.capture(), any(), anyString());
        return last(captor.getAllValues());
    }

    private static <T> T last(List<T> list) {
        return list.get(list.size() - 1);
    }

    private JsonNode data(BuddyPrompt prompt) throws Exception {
        String text = prompt.systemText();
        int start = text.indexOf(DATA) + DATA.length();
        return json.readTree(text.substring(start, text.indexOf('\n', start)));
    }

    private static List<String> sorted(JsonNode names) {
        List<String> list = new ArrayList<>();
        names.forEach(n -> list.add(n.asText()));
        return list.stream().sorted().toList();
    }

    private ActivityRecord change(TestUser user, String task, java.time.Instant at) {
        ActivityRecord r = new ActivityRecord();
        r.setUserId(user.id());
        r.setDay(clock.today());
        r.setKind(ActivityKind.CHANGED);
        r.setActor(ActivityActor.BUDDY);
        r.setTaskName(task);
        r.setDetail("start 06:00→07:00");
        r.setOccurredAt(at);
        return r;
    }

    private void note(TestUser user, LocalDate date, String text) {
        DailyReflection r = new DailyReflection();
        r.setUser(userRepository.findById(user.id()).orElseThrow());
        r.setReflectionDate(date);
        r.setFeedbackText(text);
        reflectionRepository.save(r);
    }

    private void noticed(TestUser user, String text, NoticedStatus status, String key) {
        NoticedItem item = new NoticedItem();
        item.setUserId(user.id());
        item.setKind(NoticedKind.REPEATED_DROP);
        item.setSubjectKey(key);
        item.setText(text);
        item.setStatus(status);
        item.setNoticedOn(clock.today());
        item.setClearedOn(status == NoticedStatus.CLEARED ? clock.today() : null);
        noticedRepository.save(item);
    }
}
