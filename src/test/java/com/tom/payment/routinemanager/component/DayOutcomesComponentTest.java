package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Flow: each finished day has an outcome and each routine item a drop count, from the plan (F020).
 * Rules (range clipping, ordering, counts) are in unit/DayOutcomeRulesTest.
 */
class DayOutcomesComponentTest extends BaseComponentTest {

    private static final String DEFAULT = "/api/v1/default-routine";
    private static final String DAILY = "/api/routine-manager/daily-routine";
    private static final LocalDate FIRST = LocalDate.of(2026, 11, 11);

    @Test
    void sevenDaysGiveDropsAndOneDayWithoutAPlan() throws Exception {
        clock.setToday(FIRST);
        TestUser user = newUser("outcomes");
        JsonNode routine = read(mvc.perform(as(user, get(DEFAULT + "/users/" + user.id()))).andExpect(status().isOk()));
        JsonNode items = read(mvc.perform(as(user, post(DEFAULT + "/" + routine.get("id").asText() + "/tasks"),
                        List.of(task("Run 6:00", "06:00"), task("Read", "21:00"))))
                .andExpect(status().isOk()));
        String run = items.get(0).get("id").asText();
        String read = items.get(1).get("id").asText();

        for (int i = 0; i < 7; i++) {
            LocalDate date = FIRST.plusDays(i);
            clock.setToday(date);
            day(user, date);                                  // opening Today creates the plan
            switch (i) {
                case 0, 1, 3 -> { dropTask(user, date, "Run 6:00"); setDone(user, date, "Read"); }   // "Run 6:00" is left undone: 3 drops
                case 2 -> { setDone(user, date, "Run 6:00"); setDone(user, date, "Read"); }
                case 4 -> deleteTasks(user, date, "Run 6:00", "Read");   // cleaned up: no plan
                case 5 -> { deleteTasks(user, date, "Read"); setDone(user, date, "Run 6:00"); } // removed, not dropped
                default -> {                                   // reset gives fresh copies, still linked to the routine
                    mvc.perform(as(user, post(DAILY + "/" + user.id() + "/" + date + "/reset")))
                            .andExpect(status().isNoContent());
                    setDone(user, date, "Run 6:00");
                    setDone(user, date, "Read");
                }
            }
        }
        clock.reset();                                         // 2026-11-18
        mvc.perform(as(user, put(DEFAULT + "/tasks"), List.of(Map.of("id", run, "name", "Run 7:00",
                "startTime", "07:00", "durationMinutes", 30)))).andExpect(status().isOk());
        mvc.perform(as(user, delete(DEFAULT + "/tasks").param("taskIds", read))).andExpect(status().isNoContent());

        JsonNode view = outcomes(user, user, "2026-11-11", "2026-11-18");

        assertEquals("2026-11-11", view.get("from").asText());
        assertEquals("2026-11-17", view.get("to").asText());
        JsonNode days = view.get("days");
        assertEquals(7, days.size());
        assertEquals("NO_PLAN", days.get(4).get("status").asText());
        assertEquals("Run 6:00", days.get(0).get("dropped").get(0).get("name").asText());
        assertEquals(run, days.get(0).get("dropped").get(0).get("routineItemId").asText());
        assertEquals(0, days.get(2).get("dropped").size());
        assertEquals(2, days.get(2).get("done").size());

        JsonNode items2 = view.get("routineItems");
        assertEquals(2, items2.size());
        assertItem(items2.get(0), "Run 6:00", 6, 3, 3);
        assertItem(items2.get(1), "Read", 5, 5, 0);

        setDone(user, FIRST.plusDays(1), "Run 6:00");
        assertItem(outcomes(user, user, "2026-11-11", "2026-11-18").get("routineItems").get(0), "Run 6:00", 6, 4, 2);
    }

    @Test
    void badRangesAndOtherUsersAreRefused() throws Exception {
        TestUser user = newUser("outcomes");
        TestUser other = newUser("outcomes");

        mvc.perform(as(user, get(path(user)).param("from", "2026-11-10").param("to", "2026-11-09")))
                .andExpect(error(HttpStatus.BAD_REQUEST));
        JsonNode tooLong = read(mvc.perform(as(user, get(path(user)).param("from", "2026-08-01").param("to", "2026-10-30")))
                .andExpect(error(HttpStatus.BAD_REQUEST)));
        assertEquals("Range must be at most 90 days", tooLong.get("message").asText());
        mvc.perform(as(user, get(path(user)).param("from", "2026-08-02").param("to", "2026-10-30")))
                .andExpect(status().isOk());
        mvc.perform(as(user, get(path(user)).param("from", "2026-11-10")))
                .andExpect(error(HttpStatus.BAD_REQUEST));
        mvc.perform(as(other, get(path(user)).param("from", "2026-11-10").param("to", "2026-11-11")))
                .andExpect(error(HttpStatus.FORBIDDEN));
        mvc.perform(get(path(user)).param("from", "2026-11-10").param("to", "2026-11-11"))
                .andExpect(error(HttpStatus.UNAUTHORIZED));
    }

    // ---------- helpers ----------

    private static String path(TestUser user) {
        return "/api/v1/users/" + user.id() + "/activity/days";
    }

    private JsonNode outcomes(TestUser caller, TestUser owner, String from, String to) throws Exception {
        return read(mvc.perform(as(caller, get(path(owner)).param("from", from).param("to", to)))
                .andExpect(status().isOk()));
    }

    private JsonNode day(TestUser user, LocalDate date) throws Exception {
        return read(mvc.perform(as(user, get(DAILY + "/" + user.id()).param("date", date.toString())))
                .andExpect(status().isOk()));
    }

    private JsonNode taskNamed(TestUser user, LocalDate date, String name) throws Exception {
        for (JsonNode task : day(user, date).get("tasks")) {
            if (name.equals(task.get("name").asText())) {
                return task;
            }
        }
        throw new AssertionError("no task " + name + " on " + date);
    }

    private void setDone(TestUser user, LocalDate date, String name) throws Exception {
        JsonNode task = taskNamed(user, date, name);
        mvc.perform(as(user, put(DAILY + "/tasks"), List.of(Map.of("id", task.get("id").asText(), "name", name,
                        "startTime", task.get("startTime").asText(),
                        "durationMinutes", task.get("durationMinutes").asInt(), "completed", true))))
                .andExpect(status().isOk());
    }

    private void deleteTasks(TestUser user, LocalDate date, String... names) throws Exception {
        List<String> ids = new ArrayList<>();
        for (String name : names) {
            ids.add(taskNamed(user, date, name).get("id").asText());
        }
        mvc.perform(as(user, delete(DAILY + "/tasks").param("taskIds", ids.toArray(String[]::new))))
                .andExpect(status().isNoContent());
    }

    private static void assertItem(JsonNode item, String name, int planned, int done, int dropped) {
        assertEquals(name, item.get("name").asText());
        assertEquals(planned, item.get("planned").asInt());
        assertEquals(done, item.get("done").asInt());
        assertEquals(dropped, item.get("dropped").asInt());
    }

    private static Map<String, Object> task(String name, String start) {
        return Map.of("name", name, "startTime", start, "durationMinutes", 30);
    }
}
