package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.tom.payment.routinemanager.service.BuddyPrompt;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Flow: the app sends the user's local time with every Buddy call, so Buddy can match their time
 * of day (F015, contracts/buddy-local-time.md). A missing or malformed time is ignored, never
 * refused. Windows and wording are in unit/TimeOfDayTest and TimeOfDayPromptTest.
 */
class LocalTimeComponentTest extends BaseComponentTest {

    private static final String AT_0805 = "their local time is 08:05";

    @Test
    void dailyChatPassesTheUsersLocalTime() throws Exception {
        TestUser user = newUser("time");
        sendDaily(user, "08:05");
        assertTrue(planPrompt().systemText().contains(AT_0805));
    }

    @Test
    void malformedTimeIsIgnoredAndTheChatStillWorks() throws Exception {
        TestUser user = newUser("time");
        sendDaily(user, "25:99");
        assertFalse(planPrompt().systemText().contains("their local time is"));
    }

    @Test
    void defaultRoutineChatWithoutATimeGetsNone() throws Exception {
        TestUser user = newUser("time");
        String routineId = read(mvc.perform(as(user, get("/api/v1/default-routine/users/" + user.id())))
                .andExpect(status().isOk())).get("id").asText();

        mvc.perform(as(user, post("/api/ai/chat/default-routine/" + user.id()),
                        Map.of("defaultRoutine", Map.of("id", routineId), "message", "plan my week")))
                .andExpect(status().isOk());
        assertFalse(planPrompt().systemText().contains("their local time is"));
    }

    @Test
    void reflectionChatAndNotePassTheUsersLocalTime() throws Exception {
        TestUser user = newUser("time");
        LocalDate today = clock.today();
        String reflection = "/api/routine-manager/daily-reflection/" + user.id() + "/" + today;
        mvc.perform(as(user, post(reflection))).andExpect(status().isOk());

        mvc.perform(as(user, post("/api/ai/chat/daily-reflection/" + user.id()),
                        Map.of("date", today.toString(), "message", "I slept in", "localTime", "21:10")))
                .andExpect(status().isOk());
        ArgumentCaptor<BuddyPrompt> chat = ArgumentCaptor.forClass(BuddyPrompt.class);
        verify(reflectionAi).chat(chat.capture(), any(), anyString());
        assertTrue(chat.getValue().systemText().contains("their local time is 21:10"));

        mvc.perform(as(user, post(reflection + "/feedback").param("localTime", "07:30"))).andExpect(status().isOk());
        ArgumentCaptor<BuddyPrompt> note = ArgumentCaptor.forClass(BuddyPrompt.class);
        verify(reflectionAi).feedback(note.capture(), any());
        assertTrue(note.getValue().systemText().contains("their local time is 07:30"));
    }

    private BuddyPrompt planPrompt() {
        ArgumentCaptor<BuddyPrompt> captor = ArgumentCaptor.forClass(BuddyPrompt.class);
        verify(aiChatService).chat(captor.capture(), any(), anyString());
        return captor.getValue();
    }

    private void sendDaily(TestUser user, String localTime) throws Exception {
        mvc.perform(as(user, post("/api/ai/chat/daily-routine/" + user.id()),
                        Map.of("date", clock.today().toString(), "message", "what now?", "localTime", localTime)))
                .andExpect(status().isOk());
    }
}
