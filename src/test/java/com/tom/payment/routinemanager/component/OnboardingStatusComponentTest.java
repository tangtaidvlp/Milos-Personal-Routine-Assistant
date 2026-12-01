package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/** Flow: right after sign-in the UI asks whether onboarding is done, and marks it done (bug-0006). */
class OnboardingStatusComponentTest extends BaseComponentTest {

    @Test
    void ownStatusIsReadAndMarkedDone() throws Exception {
        TestUser user = newUser("onboarding-status");
        String path = "/api/users/" + user.id() + "/onboarding/complete";

        JsonNode before = read(mvc.perform(as(user, get(path))).andExpect(status().isOk()));
        assertFalse(before.get("onboardCompleted").asBoolean());

        JsonNode done = read(mvc.perform(as(user, post(path))).andExpect(status().isOk()));
        assertTrue(done.get("onboardCompleted").asBoolean());

        JsonNode after = read(mvc.perform(as(user, get(path))).andExpect(status().isOk()));
        assertEquals(true, after.get("onboardCompleted").asBoolean());
    }

    @Test
    void anotherUsersStatusIsRefused() throws Exception {
        TestUser user = newUser("onboarding-status");
        TestUser other = newUser("onboarding-status");
        String path = "/api/users/" + other.id() + "/onboarding/complete";

        mvc.perform(as(user, get(path))).andExpect(error(HttpStatus.FORBIDDEN));
        mvc.perform(as(user, post(path))).andExpect(error(HttpStatus.FORBIDDEN));
    }

    @Test
    void unknownUserIsNotFound() throws Exception {
        TestUser user = newUser("onboarding-status");
        String path = "/api/users/" + UUID.randomUUID() + "/onboarding/complete";

        mvc.perform(as(user, get(path))).andExpect(error(HttpStatus.NOT_FOUND));
        mvc.perform(as(user, post(path))).andExpect(error(HttpStatus.NOT_FOUND));
    }
}
