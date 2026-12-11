package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.ResultActions;

import com.tom.payment.routinemanager.model.AppEvent;
import com.tom.payment.routinemanager.model.AppEventKind;
import com.tom.payment.routinemanager.repository.AppEventRepository;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/** Flow: the app reports usage events and the server stores them with the user's local date and time (F025). */
class AppEventsComponentTest extends BaseComponentTest {

    @Autowired private AppEventRepository events;

    @Test
    void eachKindIsStoredOnceWithTheUsersLocalDateAndTime() throws Exception {
        TestUser user = newUser("events");
        mvc.perform(as(user, put("/api/v1/users/" + user.id() + "/time-zone"), Map.of("timeZone", "Asia/Tokyo")))
                .andExpect(status().isNoContent());
        ZonedDateTime tokyo = clock.instant().atZone(ZoneId.of("Asia/Tokyo"));

        for (AppEventKind kind : AppEventKind.values()) {
            record(user, kind.name()).andExpect(status().isNoContent());
        }

        List<AppEvent> stored = events.findByUserIdAndOccurredAtGreaterThanEqual(user.id(), clock.instant().minus(Duration.ofDays(1)));
        assertEquals(AppEventKind.values().length, stored.size());
        for (AppEvent event : stored) {
            assertEquals(clock.instant(), event.getOccurredAt());
            assertEquals(tokyo.toLocalTime(), event.getLocalTime());
            assertEquals(tokyo.toLocalDate(), event.getLocalDate());
        }
    }

    @Test
    void anAppOpenedWithinThirtyMinutesIsSkippedButOtherKindsAreNot() throws Exception {
        TestUser user = newUser("events");

        record(user, "APP_OPENED").andExpect(status().isNoContent());
        clock.advance(Duration.ofMinutes(29));
        record(user, "APP_OPENED").andExpect(status().isNoContent());
        record(user, "BUDDY_MESSAGE").andExpect(status().isNoContent());
        assertEquals(2, count(user));

        clock.advance(Duration.ofMinutes(2));
        record(user, "APP_OPENED").andExpect(status().isNoContent());
        assertEquals(3, count(user));
    }

    @Test
    void anUnknownOrMissingKindIsRefused() throws Exception {
        TestUser user = newUser("events");

        record(user, "SOMETHING_ELSE").andExpect(error(HttpStatus.BAD_REQUEST));
        mvc.perform(as(user, post(path(user)), Map.of())).andExpect(error(HttpStatus.BAD_REQUEST));
        assertEquals(0, count(user));
    }

    @Test
    void onlyTheOwnerRecordsEvents() throws Exception {
        TestUser owner = newUser("events");
        TestUser other = newUser("events");

        record(owner, other, "APP_OPENED").andExpect(error(HttpStatus.FORBIDDEN));
        assertEquals(0, count(owner));
    }

    @Test
    void retentionDeletesOnlyEventsOlderThanNinetyDays() throws Exception {
        TestUser user = newUser("events");
        AppEvent old = seed(user, Duration.ofDays(91));
        AppEvent recent = seed(user, Duration.ofDays(89));

        mvc.perform(as(user, post("/api/support/cron/activity-retention"))).andExpect(status().isOk());

        assertFalse(events.existsById(old.getId()));
        assertTrue(events.existsById(recent.getId()));
    }

    private AppEvent seed(TestUser user, Duration age) {
        AppEvent event = new AppEvent();
        event.setUserId(user.id());
        event.setKind(AppEventKind.BUDDY_MESSAGE);
        event.setOccurredAt(clock.instant().minus(age));
        event.setLocalDate(clock.today().minusDays(age.toDays()));
        event.setLocalTime(LocalTime.of(9, 0));
        return events.save(event);
    }

    private long count(TestUser user) {
        return events.findByUserIdAndOccurredAtGreaterThanEqual(user.id(), clock.instant().minus(Duration.ofDays(1))).size();
    }

    private static String path(TestUser user) {
        return "/api/v1/users/" + user.id() + "/events";
    }

    private ResultActions record(TestUser user, String kind) throws Exception {
        return mvc.perform(as(user, post(path(user)), Map.of("kind", kind)));
    }

    private ResultActions record(TestUser caller, TestUser owner, String kind) throws Exception {
        return mvc.perform(as(caller, post(path(owner)), Map.of("kind", kind)));
    }
}
