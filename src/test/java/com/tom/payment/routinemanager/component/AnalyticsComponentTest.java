package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.model.AppEvent;
import com.tom.payment.routinemanager.model.AppEventKind;
import com.tom.payment.routinemanager.repository.AppEventRepository;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/**
 * Flow: the owner reads usage figures of the last 7 or 30 finished days (F025). Figure rules are in
 * unit/AnalyticsRulesTest and unit/DayOutcomeRulesTest.
 */
class AnalyticsComponentTest extends BaseComponentTest {

    private static final LocalDate DAY1 = LocalDate.of(2026, 11, 11);   // a week before the test clock's 18th

    @Autowired private AppEventRepository events;

    @Test
    void sevenFinishedDaysGiveTheFigures() throws Exception {
        TestUser user = userWithWeek();
        event(user, AppEventKind.APP_OPENED, DAY1);
        event(user, AppEventKind.APP_OPENED, DAY1);                       // same day: counts once
        event(user, AppEventKind.APP_OPENED, DAY1.plusDays(3));
        event(user, AppEventKind.APP_OPENED, DAY1.plusDays(7));           // today: outside the range
        event(user, AppEventKind.BUDDY_MESSAGE, DAY1.plusDays(1));        // not an app open

        JsonNode view = analytics(user, 7);

        assertEquals("2026-11-11", view.get("from").asText());
        assertEquals("2026-11-17", view.get("to").asText());
        assertEquals(7, view.get("finishedDays").asInt());
        assertEquals(11, view.get("done").asInt());
        assertEquals(3, view.get("dropped").asInt());
        assertEquals(79, view.get("completionRate").asInt());
        assertTrue(view.get("previousCompletionRate").isNull());
        assertEquals(0, view.get("noPlanDays").asInt());
        assertEquals(2, view.get("appUseDays").asInt());
        assertEquals(7, view.get("days").size());
        assertEquals("PLANNED", view.get("days").get(0).get("status").asText());
        assertEquals(1, view.get("days").get(0).get("dropped").asInt());
        assertEquals("Run 6:00", view.get("mostDropped").get(0).get("name").asText());
        assertEquals(3, view.get("mostDropped").get(0).get("dropped").asInt());
        assertEquals(7, view.get("mostDropped").get(0).get("planned").asInt());
        assertEquals("Read", view.get("alwaysDone").get(0).get("name").asText());
        assertTrue(view.get("bestWeekday").isNull());
        assertTrue(view.get("hardestWeekday").isNull());
    }

    @Test
    void categoryMinutesCountDoneTasksPerDayAndInTotal() throws Exception {
        TestUser user = userWithWeek();   // Run 6:00 (30 min) dropped on days 0, 2, 4; Read (30 min) always done
        JsonNode categories = read(mvc.perform(as(user, get("/api/v1/users/" + user.id() + "/task-categories")))
                .andExpect(status().isOk()));
        String work = categories.get(4).get("id").asText();   // Work & Study sorts last
        assertEquals("Work & Study", categories.get(4).get("name").asText());
        for (LocalDate day : new LocalDate[] {DAY1, DAY1.plusDays(1)}) {
            for (JsonNode task : read(mvc.perform(as(user, get("/api/routine-manager/daily-routine/" + user.id())
                    .param("date", day.toString()))).andExpect(status().isOk())).get("tasks")) {
                if ("Read".equals(task.get("name").asText())) {
                    mvc.perform(as(user, put("/api/routine-manager/daily-routine/tasks"), List.of(Map.of(
                            "id", task.get("id").asText(), "name", "Read", "startTime", task.get("startTime").asText(),
                            "durationMinutes", 30, "completed", true, "categoryId", work)))).andExpect(status().isOk());
                }
            }
        }

        JsonNode view = analytics(user, 7);

        assertEquals(2, view.get("categoryTotals").size());
        assertTrue(view.at("/categoryTotals/0/categoryId").isNull());
        assertEquals("Uncategorised", view.at("/categoryTotals/0/name").asText());
        assertEquals(270, view.at("/categoryTotals/0/minutes").asInt());   // 330 done minutes - 60 in Work & Study
        assertEquals(work, view.at("/categoryTotals/1/categoryId").asText());
        assertEquals("Work & Study", view.at("/categoryTotals/1/name").asText());
        assertEquals(60, view.at("/categoryTotals/1/minutes").asInt());
        assertEquals(1, view.at("/days/0/categories").size());            // day 0: Run was dropped
        assertEquals(30, view.at("/days/0/categories/0/minutes").asInt());
        assertEquals(2, view.at("/days/1/categories").size());
    }

    @Test
    void aRangeLongerThanTheAccountHoldsOnlyItsFinishedDays() throws Exception {
        TestUser user = userWithWeek();

        assertEquals(7, analytics(user, 30).get("finishedDays").asInt());
    }

    @Test
    void daysOtherThanSevenOrThirtyAreRefused() throws Exception {
        TestUser user = newUser("analytics");

        mvc.perform(as(user, get(path(user)).param("days", "14"))).andExpect(error(HttpStatus.BAD_REQUEST));
    }

    @Test
    void onlyTheOwnerReadsTheFigures() throws Exception {
        TestUser owner = newUser("analytics");
        TestUser other = newUser("analytics");

        mvc.perform(as(other, get(path(owner)).param("days", "7"))).andExpect(error(HttpStatus.FORBIDDEN));
    }

    /** A week of Run 6:00 left undone on days 0, 2, 4 and Read always done; the clock ends on the 18th. */
    private TestUser userWithWeek() throws Exception {
        clock.setToday(DAY1);
        TestUser user = newUser("analytics");
        addRoutineTasks(user, routineId(user), "Run 6:00", "06:00", "Read", "21:00");
        for (int i = 0; i < 7; i++) {
            LocalDate day = DAY1.plusDays(i);
            clock.setToday(day);
            completeTask(user, day, "Read");
            if (Set.of(0, 2, 4).contains(i)) {
                dropTask(user, day, "Run 6:00");
            } else {
                completeTask(user, day, "Run 6:00");
            }
        }
        clock.setToday(DAY1.plusDays(7));
        return user;
    }

    private void event(TestUser user, AppEventKind kind, LocalDate date) {
        AppEvent event = new AppEvent();
        event.setUserId(user.id());
        event.setKind(kind);
        event.setOccurredAt(date.atTime(9, 0).toInstant(ZoneOffset.UTC));
        event.setLocalDate(date);
        event.setLocalTime(LocalTime.of(9, 0));
        events.save(event);
    }

    private static String path(TestUser user) {
        return "/api/v1/users/" + user.id() + "/analytics";
    }

    private JsonNode analytics(TestUser user, int days) throws Exception {
        return read(mvc.perform(as(user, get(path(user)).param("days", String.valueOf(days))))
                .andExpect(status().isOk()));
    }
}
