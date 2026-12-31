package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.model.DailyRoutine;
import com.tom.payment.routinemanager.repository.DailyRoutineRepository;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Flow: the plan sweep creates each user's plan for their own local day, once (F020). Triggered through
 * the cron support endpoint. At 2026-11-18 12:00 UTC it is the 19th in Pacific/Kiritimati and the 18th in
 * Pacific/Pago_Pago.
 */
class PlanSweepComponentTest extends BaseComponentTest {

    private static final String DEFAULT = "/api/v1/default-routine";
    private static final LocalDate THE_18TH = LocalDate.of(2026, 11, 18);
    private static final LocalDate THE_19TH = LocalDate.of(2026, 11, 19);

    @Autowired private DailyRoutineRepository dailyRoutineRepository;
    @Autowired private TransactionTemplate tx;

    @Test
    void everyUserGetsTheirOwnLocalDayOnceWithTheRoutinesTasks() throws Exception {
        TestUser ahead = userWithRoutine("Pacific/Kiritimati");
        TestUser behind = userWithRoutine("Pacific/Pago_Pago");
        TestUser unset = userWithRoutine(null);
        clock.setInstant(Instant.parse("2026-11-18T12:00:00Z"));
        LocalDate serverToday = clock.today();

        sweep(ahead);
        sweep(ahead);

        assertEquals(1, plans(ahead, THE_19TH).size());
        assertEquals(0, plans(ahead, THE_18TH).size());
        assertEquals(1, plans(behind, THE_18TH).size());
        assertEquals(0, plans(behind, THE_19TH).size());
        assertEquals(1, plans(unset, serverToday).size());
        for (var pair : List.of(Map.entry(ahead, THE_19TH), Map.entry(behind, THE_18TH), Map.entry(unset, serverToday))) {
            DailyRoutine plan = plans(pair.getKey(), pair.getValue()).get(0);
            assertEquals(List.of("Coffee"), tx.execute(status -> dailyRoutineRepository.findById(plan.getId()).orElseThrow().getTasks().stream().map(t -> t.getName()).toList()));
        }
    }

    @Test
    void aUserStillInOnboardingIsSkippedSoTodayCopiesTheFinishedRoutine() throws Exception {
        for (String zone : Arrays.asList("Pacific/Kiritimati", null)) {
            TestUser user = newUserIn(zone);
            clock.setInstant(Instant.parse("2026-11-18T12:00:00Z"));
            LocalDate today = zone == null ? clock.today() : THE_19TH;

            sweep(user);
            assertEquals(0, plans(user, today).size());

            addCoffee(user);
            completeOnboarding(user);
            assertEquals("Coffee", openDay(user, today).get("tasks").get(0).get("name").asText());
        }
    }

    // ---------- helpers ----------

    private TestUser userWithRoutine(String zone) throws Exception {
        TestUser user = newUserIn(zone);
        addCoffee(user);
        completeOnboarding(user);
        return user;
    }

    private TestUser newUserIn(String zone) throws Exception {
        TestUser user = newUser("sweep");
        if (zone != null) {
            mvc.perform(as(user, put("/api/v1/users/" + user.id() + "/time-zone"), Map.of("timeZone", zone)))
                    .andExpect(status().isNoContent());
        }
        return user;
    }

    private void addCoffee(TestUser user) throws Exception {
        JsonNode routine = read(mvc.perform(as(user, get(DEFAULT + "/users/" + user.id()))).andExpect(status().isOk()));
        mvc.perform(as(user, post(DEFAULT + "/" + routine.get("id").asText() + "/tasks"),
                        List.of(Map.of("name", "Coffee", "startTime", "08:00", "durationMinutes", 15))))
                .andExpect(status().isOk());
    }

    private void sweep(TestUser caller) throws Exception {
        mvc.perform(as(caller, post("/api/support/cron/spawn-daily-task"))).andExpect(status().isOk());
    }

    private List<DailyRoutine> plans(TestUser user, LocalDate date) {
        return dailyRoutineRepository.findAll().stream()
                .filter(r -> r.getUser().getId().equals(user.id()) && date.equals(r.getDate())).toList();
    }
}
