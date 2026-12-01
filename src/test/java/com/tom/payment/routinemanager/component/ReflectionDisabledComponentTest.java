package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.repository.DailyReflectionRepository;
import com.tom.payment.routinemanager.service.BuddyPrompt;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/** Flow: with Reflection switched off every reflection endpoint is gone and nothing changes (F024). */
class ReflectionDisabledComponentTest extends BaseComponentTest {

    @Autowired private DailyReflectionRepository reflections;

    @Test
    void everyReflectionEndpointAnswersNotFoundAndKeepsTheSavedReflection() throws Exception {
        TestUser user = newUser("refl-off");
        LocalDate today = clock.today();
        String base = "/api/routine-manager/daily-reflection/" + user.id() + "/" + today;
        // Saved while it was on.
        JsonNode saved = read(mvc.perform(as(user, post(base))));
        long before = reflections.count();

        doReturn(false).when(reflectionProps).enabled();

        String task = "[{\"name\":\"Walk\",\"startTime\":\"10:00\",\"durationMinutes\":30}]";
        for (MockHttpServletRequestBuilder request : List.of(
                get(base),
                post(base),
                post(base + "/tasks").contentType("application/json").content(task),
                put(base + "/tasks").contentType("application/json").content(task),
                delete(base + "/tasks").param("taskIds", java.util.UUID.randomUUID().toString()),
                post(base + "/feedback"))) {
            String message = read(mvc.perform(as(user, request)).andExpect(error(HttpStatus.NOT_FOUND))).get("message").asText();
            assertEquals("Reflection is not available", message);
        }

        // Unknown user and a future date also get 404 first, before any other check.
        mvc.perform(as(user, get("/api/routine-manager/daily-reflection/" + java.util.UUID.randomUUID() + "/" + today.plusDays(5))))
                .andExpect(error(HttpStatus.NOT_FOUND));

        assertEquals(before, reflections.count());
        doReturn(true).when(reflectionProps).enabled();
        JsonNode again = read(mvc.perform(as(user, get(base))));
        assertEquals(saved.get("id").asText(), again.get("id").asText());
        assertEquals(saved.get("tasks").size(), again.get("tasks").size());
    }

    @Test
    void aStaleReflectionPageIsTreatedAsTheTodayPage() throws Exception {
        doReturn(false).when(reflectionProps).enabled();
        TestUser user = newUser("refl-off");
        LocalDate tomorrow = clock.today().plusDays(1);

        JsonNode reply = read(sendBuddy(user, "hi", reflectionPage(tomorrow)).andExpect(status().isOk()));

        assertEquals(0, reply.get("changes").size());
        ArgumentCaptor<BuddyPrompt> captor = ArgumentCaptor.forClass(BuddyPrompt.class);
        verify(buddyAi).chat(captor.capture(), any(), anyString(), any());
        String text = captor.getValue().systemText();
        assertTrue(text.contains("Page in view: Today"));
        assertFalse(text.contains("Page in view: Reflection"));
    }
}
