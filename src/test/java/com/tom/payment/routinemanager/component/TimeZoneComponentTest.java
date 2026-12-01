package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.repository.UserRepository;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Flow: the UI sends the device's time zone and "today" follows it (F020). Zone maths is in
 * unit/UserZoneRulesTest. The test instant is 2026-11-18 12:00 UTC: already the 19th in
 * Pacific/Kiritimati (+14), still the 18th in Pacific/Pago_Pago (-11).
 */
class TimeZoneComponentTest extends BaseComponentTest {

    private static final String DEFAULT = "/api/v1/default-routine";
    private static final String DAILY = "/api/routine-manager/daily-routine";
    private static final Instant NOON_UTC = Instant.parse("2026-11-18T12:00:00Z");
    private static final LocalDate THE_18TH = LocalDate.of(2026, 11, 18);
    private static final LocalDate THE_19TH = LocalDate.of(2026, 11, 19);

    @Autowired private UserRepository userRepository;

    @Test
    void theZoneIsStoredAndASecondSendOfTheSameZoneIsFine() throws Exception {
        TestUser user = newUser("zone");
        assertNull(userRepository.findById(user.id()).orElseThrow().getTimeZone());

        putZone(user, "Asia/Ho_Chi_Minh").andExpect(status().isNoContent());
        putZone(user, "Asia/Ho_Chi_Minh").andExpect(status().isNoContent());
        assertEquals("Asia/Ho_Chi_Minh", userRepository.findById(user.id()).orElseThrow().getTimeZone());

        putZone(user, "Europe/Paris").andExpect(status().isNoContent());
        assertEquals("Europe/Paris", userRepository.findById(user.id()).orElseThrow().getTimeZone());
    }

    @Test
    void aBadZoneIsRefusedAndTheStoredOneStays() throws Exception {
        TestUser user = newUser("zone");
        putZone(user, "Asia/Tokyo").andExpect(status().isNoContent());

        for (String bad : List.of("", "   ", "Mars/Olympus", "Europe/" + "a".repeat(58))) {
            JsonNode refusal = read(putZone(user, bad).andExpect(error(HttpStatus.BAD_REQUEST)));
            assertEquals("Unknown time zone", refusal.get("message").asText());
        }
        mvc.perform(as(user, put(path(user.id())), Map.of())).andExpect(error(HttpStatus.BAD_REQUEST));
        assertEquals("Asia/Tokyo", userRepository.findById(user.id()).orElseThrow().getTimeZone());
    }

    @Test
    void onlyTheUserCanSetTheirZone() throws Exception {
        TestUser owner = newUser("zone");
        TestUser other = newUser("zone");

        mvc.perform(as(other, put(path(owner.id())), Map.of("timeZone", "Asia/Tokyo")))
                .andExpect(error(HttpStatus.FORBIDDEN));
        mvc.perform(as(owner, put(path(UUID.randomUUID())), Map.of("timeZone", "Asia/Tokyo")))
                .andExpect(error(HttpStatus.NOT_FOUND));
        mvc.perform(put(path(owner.id())).contentType("application/json").content("{\"timeZone\":\"Asia/Tokyo\"}"))
                .andExpect(error(HttpStatus.UNAUTHORIZED));
        assertNull(userRepository.findById(owner.id()).orElseThrow().getTimeZone());
    }

    @Test
    void todayIsTheUsersLocalDayAndPastDaysFollowIt() throws Exception {
        TestUser user = newUser("zone");
        addTemplateTask(user, "Coffee");
        putZone(user, "Pacific/Kiritimati").andExpect(status().isNoContent());
        clock.setInstant(NOON_UTC);

        JsonNode today = read(mvc.perform(as(user, get(DAILY + "/" + user.id()))).andExpect(status().isOk()));
        assertEquals(THE_19TH.toString(), today.get("date").asText());
        assertEquals(1, today.get("tasks").size());

        JsonNode refusal = read(mvc.perform(as(user, post(reset(user, THE_18TH))))
                .andExpect(error(HttpStatus.BAD_REQUEST)));
        assertEquals("Past days can't be reset", refusal.get("message").asText());
        mvc.perform(as(user, post(reflection(user, THE_19TH)))).andExpect(status().isOk());
    }

    @Test
    void aDayAheadOfTheUsersClockCannotBeReflectedOn() throws Exception {
        TestUser user = newUser("zone");
        putZone(user, "Pacific/Pago_Pago").andExpect(status().isNoContent());
        clock.setInstant(NOON_UTC);

        mvc.perform(as(user, post(reflection(user, THE_19TH)))).andExpect(error(HttpStatus.BAD_REQUEST));
        mvc.perform(as(user, post(reflection(user, THE_18TH)))).andExpect(status().isOk());
    }

    // ---------- helpers ----------

    private org.springframework.test.web.servlet.ResultActions putZone(TestUser user, String zone) throws Exception {
        return mvc.perform(as(user, put(path(user.id())), Map.of("timeZone", zone)));
    }

    private static String path(UUID userId) {
        return "/api/v1/users/" + userId + "/time-zone";
    }

    private static String reset(TestUser user, LocalDate date) {
        return DAILY + "/" + user.id() + "/" + date + "/reset";
    }

    private static String reflection(TestUser user, LocalDate date) {
        return "/api/routine-manager/daily-reflection/" + user.id() + "/" + date;
    }

    private void addTemplateTask(TestUser user, String name) throws Exception {
        JsonNode routine = read(mvc.perform(as(user, get(DEFAULT + "/users/" + user.id()))).andExpect(status().isOk()));
        mvc.perform(as(user, post(DEFAULT + "/" + routine.get("id").asText() + "/tasks"),
                        List.of(Map.of("name", name, "startTime", "08:00", "durationMinutes", 15))))
                .andExpect(status().isOk());
    }
}
