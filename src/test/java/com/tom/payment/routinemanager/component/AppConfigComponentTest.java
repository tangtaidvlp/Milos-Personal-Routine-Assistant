package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;
import org.springframework.http.HttpStatus;

/** Flow: the app reads the app-wide settings (F024). */
class AppConfigComponentTest extends BaseComponentTest {

    @Test
    void reflectionIsEnabledInTheTestProfile() throws Exception {
        TestUser user = newUser("config");
        JsonNode body = read(mvc.perform(as(user, get("/api/v1/app-config"))).andExpect(status().isOk()));
        assertTrue(body.get("reflectionEnabled").asBoolean());
    }

    @Test
    void aheadPlanDaysIsReported() throws Exception {
        TestUser user = newUser("config");
        JsonNode body = read(mvc.perform(as(user, get("/api/v1/app-config"))).andExpect(status().isOk()));
        assertEquals(7, body.get("aheadPlanDays").asInt());
    }

    @Test
    void reflectionOffIsReported() throws Exception {
        doReturn(false).when(reflectionProps).enabled();
        TestUser user = newUser("config");
        JsonNode body = read(mvc.perform(as(user, get("/api/v1/app-config"))).andExpect(status().isOk()));
        assertFalse(body.get("reflectionEnabled").asBoolean());
    }

    @Test
    void withoutTokenIsRefused() throws Exception {
        mvc.perform(get("/api/v1/app-config")).andExpect(error(HttpStatus.UNAUTHORIZED));
    }
}
