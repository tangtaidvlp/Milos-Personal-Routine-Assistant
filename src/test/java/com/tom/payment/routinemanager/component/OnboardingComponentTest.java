package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Autowired;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.model.DefaultRoutine;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.DefaultRoutineRepository;
import com.tom.payment.routinemanager.repository.UserRepository;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Flow: a new user registers and gets one empty daily routine to fill in
 * during onboarding (specs/F045-remake-onboarding).
 */
class OnboardingComponentTest extends BaseComponentTest {

    @Autowired private UserRepository userRepository;
    @Autowired private DefaultRoutineRepository defaultRoutineRepository;

    @Test
    void registrationCreatesOnlyAnEmptyDailyRoutine() throws Exception {
        TestUser user = newUser("onboarding");
        User stored = userRepository.findById(user.id()).orElseThrow();
        assertTrue(defaultRoutineRepository.findByUserAndRoutineType(stored, DefaultRoutine.RoutineTypeEnum.WEEKEND).isEmpty());

        JsonNode daily = routine(user, "DAILY");
        assertEquals("Daily Routine", daily.get("name").asText());
        assertEquals("DAILY", daily.get("routineType").asText());
        assertEquals(0, daily.get("tasks").size());
    }

    @Test
    void theFirstWeekendRequestCreatesAnEmptyRoutineAndLaterOnesReturnIt() throws Exception {
        TestUser user = newUser("onboarding");

        JsonNode first = routine(user, "WEEKEND");
        JsonNode second = routine(user, "WEEKEND");
        assertEquals("Weekend Routine", first.get("name").asText());
        assertEquals("WEEKEND", first.get("routineType").asText());
        assertEquals(0, first.get("tasks").size());
        assertEquals(first.get("id").asText(), second.get("id").asText());
    }

    @Test
    void routineTypeDefaultsToDaily() throws Exception {
        TestUser user = newUser("onboarding");
        JsonNode routine = read(mvc.perform(as(user, get("/api/v1/default-routine/users/" + user.id())))
                .andExpect(status().isOk()));
        assertEquals("DAILY", routine.get("routineType").asText());
    }

    @Test
    void unknownRoutineTypeIsRefused() throws Exception {
        TestUser user = newUser("onboarding");
        mvc.perform(as(user, get("/api/v1/default-routine/users/" + user.id()).param("type", "FOO")))
                .andExpect(error(HttpStatus.BAD_REQUEST));
    }

    @Test
    void requestWithoutTokenIsNotAuthenticated() throws Exception {
        TestUser user = newUser("onboarding");
        mvc.perform(get("/api/v1/default-routine/users/" + user.id()).param("type", "WEEKEND"))
                .andExpect(error(HttpStatus.UNAUTHORIZED));
    }

    private JsonNode routine(TestUser user, String type) throws Exception {
        return read(mvc.perform(as(user, get("/api/v1/default-routine/users/" + user.id()).param("type", type)))
                .andExpect(status().isOk()));
    }
}
