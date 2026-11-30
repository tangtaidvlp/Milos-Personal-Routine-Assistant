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

        sendBuddy(user, "plan my week", routinePage(routineId)).andExpect(status().isOk());
        assertFalse(planPrompt().systemText().contains("their local time is"));
    }

    @Test
    void reflectionChatAndNotePassTheUsersLocalTime() throws Exception {
        TestUser user = newUser("time");
        LocalDate today = clock.today();
        String reflection = "/api/routine-manager/daily-reflection/" + user.id() + "/" + today;
        mvc.perform(as(user, post(reflection))).andExpect(status().isOk());

        sendBuddy(user, "I slept in", reflectionPage(today), "21:10").andExpect(status().isOk());
        ArgumentCaptor<BuddyPrompt> chat = ArgumentCaptor.forClass(BuddyPrompt.class);
        verify(buddyAi).chat(chat.capture(), any(), anyString(), any());
        assertTrue(chat.getValue().systemText().contains("their local time is 21:10"));

        mvc.perform(as(user, post(reflection + "/feedback").param("localTime", "07:30"))).andExpect(status().isOk());
        ArgumentCaptor<BuddyPrompt> note = ArgumentCaptor.forClass(BuddyPrompt.class);
        verify(buddyAi).feedback(note.capture(), any());
        assertTrue(note.getValue().systemText().contains("their local time is 07:30"));
    }

    private BuddyPrompt planPrompt() {
        ArgumentCaptor<BuddyPrompt> captor = ArgumentCaptor.forClass(BuddyPrompt.class);
        verify(buddyAi).chat(captor.capture(), any(), anyString(), any());
        return captor.getValue();
    }

    private void sendDaily(TestUser user, String localTime) throws Exception {
        sendBuddy(user, "what now?", todayPage(clock.today()), localTime).andExpect(status().isOk());
    }
}
