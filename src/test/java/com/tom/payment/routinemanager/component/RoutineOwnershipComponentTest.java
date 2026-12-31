package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.repository.DefaultRoutineRepository;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/** B021: routines and tasks can only be read and changed by their owner. */
class RoutineOwnershipComponentTest extends BaseComponentTest {

    private static final String DEFAULT = "/api/v1/default-routine";
    private static final String DAILY = "/api/routine-manager/daily-routine";

    @Autowired
    private DefaultRoutineRepository defaultRoutines;

    /** A user with one task today and one in the weekday routine. */
    private record Owner(TestUser user, String dayId, String dailyTaskId, String routineId, String routineTaskId) {
    }

    @Test
    void anotherUsersIdsAreForbiddenOnEveryDailyEndpoint() throws Exception {
        Owner a = owner("a");
        TestUser b = newUser("b");
        LocalDate tomorrow = clock.today().plusDays(1);
        String userDays = DAILY + "/" + a.user().id();

        assertAll(
                forbidden(a, b, get(userDays), null),
                forbidden(a, b, post(userDays).param("date", tomorrow.toString()), null),
                forbidden(a, b, post(DAILY + "/" + a.dayId() + "/tasks"), List.of(task("Intruder"))),
                forbidden(a, b, put(DAILY + "/tasks"), List.of(task("Hijacked", a.dailyTaskId()))),
                forbidden(a, b, delete(DAILY + "/tasks").param("taskIds", a.dailyTaskId()), null));
        // A day that was never saved reads without an id: B did not create it.
        assertEquals(true, read(mvc.perform(as(a.user(), get(userDays).param("date", tomorrow.toString()))))
                .get("id").isNull());
    }

    @Test
    void anotherUsersIdsAreForbiddenOnEveryDefaultRoutineEndpoint() throws Exception {
        Owner a = owner("a");
        TestUser b = newUser("b");
        String userRoutine = DEFAULT + "/users/" + a.user().id();
        Map<String, Object> replacement = Map.of("name", "Hijacked", "tasks", List.of());

        assertAll(
                forbidden(a, b, get(userRoutine), null),
                forbidden(a, b, post(userRoutine), replacement),
                forbidden(a, b, put(DEFAULT + "/" + a.routineId()), replacement),
                forbidden(a, b, post(DEFAULT + "/" + a.routineId() + "/tasks"), List.of(task("Intruder"))),
                forbidden(a, b, put(DEFAULT + "/tasks"), List.of(task("Hijacked", a.routineTaskId()))),
                forbidden(a, b, delete(DEFAULT + "/tasks").param("taskIds", a.routineTaskId()), null));
    }

    @Test
    void unknownRoutineAndTaskIdsAreNotFound() throws Exception {
        TestUser user = newUser("unknown");
        String unknown = UUID.randomUUID().toString();

        assertAll(Stream.of(
                        as(user, post(DAILY + "/" + unknown + "/tasks"), List.of(task("X"))),
                        as(user, put(DAILY + "/tasks"), List.of(task("X", unknown))),
                        as(user, put(DAILY + "/tasks"), List.of(task("X"))),
                        as(user, put(DEFAULT + "/" + unknown), Map.of("name", "X")),
                        as(user, post(DEFAULT + "/" + unknown + "/tasks"), List.of(task("X"))),
                        as(user, put(DEFAULT + "/tasks"), List.of(task("X", unknown))),
                        as(user, put(DEFAULT + "/tasks"), List.of(task("X"))))
                .map(request -> () -> mvc.perform(request).andExpect(error(HttpStatus.NOT_FOUND))));
    }

    @Test
    void deletingAnAlreadyDeletedTaskIsHarmless() throws Exception {
        Owner a = owner("a");
        for (int i = 0; i < 2; i++) {
            mvc.perform(as(a.user(), delete(DAILY + "/tasks").param("taskIds", a.dailyTaskId())))
                    .andExpect(status().isNoContent());
            mvc.perform(as(a.user(), delete(DEFAULT + "/tasks").param("taskIds", a.routineTaskId())))
                    .andExpect(status().isNoContent());
        }
    }

    @Test
    void aBatchWithOneForeignTaskChangesNothing() throws Exception {
        Owner a = owner("a");
        Owner b = owner("b");
        String before = stored(b);

        assertAll(
                forbidden(a, b.user(), put(DAILY + "/tasks"),
                        List.of(task("Mine", b.dailyTaskId()), task("Theirs", a.dailyTaskId()))),
                forbidden(a, b.user(), delete(DAILY + "/tasks").param("taskIds", b.dailyTaskId(), a.dailyTaskId()), null),
                forbidden(a, b.user(), put(DEFAULT + "/tasks"),
                        List.of(task("Mine", b.routineTaskId()), task("Theirs", a.routineTaskId()))),
                forbidden(a, b.user(),
                        delete(DEFAULT + "/tasks").param("taskIds", b.routineTaskId(), a.routineTaskId()), null));
        assertEquals(before, stored(b));
    }

    @Test
    void anExistingIdInACreateBodyMakesANewRow() throws Exception {
        Owner a = owner("a");
        Owner b = owner("b");
        String before = stored(a);

        JsonNode daily = ok(b.user(), post(DAILY + "/" + b.dayId() + "/tasks"),
                List.of(task("Daily copy", a.dailyTaskId())));
        assertNotEquals(a.dailyTaskId(), daily.get(0).get("id").asText());
        assertEquals(before, stored(a));

        JsonNode added = ok(b.user(), post(DEFAULT + "/" + b.routineId() + "/tasks"),
                List.of(task("Routine copy", a.routineTaskId())));
        assertNotEquals(a.routineTaskId(), added.get(0).get("id").asText());
        assertEquals(before, stored(a));

        Map<String, Object> body = Map.of("id", a.routineId(), "name", "Mine", "routineType", "DAILY",
                "tasks", List.of(task("Replaced", a.routineTaskId())));
        for (MockHttpServletRequestBuilder replace : List.of(post(DEFAULT + "/users/" + b.user().id()),
                put(DEFAULT + "/" + b.routineId()))) {
            JsonNode routine = ok(b.user(), replace, body);
            assertEquals(b.routineId(), routine.get("id").asText());
            assertNotEquals(a.routineTaskId(), routine.get("tasks").get(0).get("id").asText());
            assertEquals(before, stored(a));
        }

        // The API can't leave a user without a routine of a type, so remove one to reach the insert path.
        defaultRoutines.deleteById(UUID.fromString(ok(b.user(),
                get(DEFAULT + "/users/" + b.user().id()).param("type", "WEEKEND"), null).get("id").asText()));
        JsonNode created = ok(b.user(), post(DEFAULT + "/users/" + b.user().id()),
                Map.of("id", a.routineId(), "name", "Weekend", "routineType", "WEEKEND",
                        "tasks", List.of(task("New", a.routineTaskId()))));
        assertNotEquals(a.routineId(), created.get("id").asText());
        assertNotEquals(a.routineTaskId(), created.get("tasks").get(0).get("id").asText());
        assertEquals(before, stored(a));
    }

    private Owner owner(String prefix) throws Exception {
        TestUser user = newUser(prefix);
        String routineId = routineId(user);
        String routineTaskId = addRoutineTasks(user, routineId, "Template", "07:00").get(0).get("id").asText();
        JsonNode day = openDay(user, clock.today());
        return new Owner(user, day.get("id").asText(), day.get("tasks").get(0).get("id").asText(), routineId,
                routineTaskId);
    }

    /** The owner's day and weekday routine as they read them. */
    private String stored(Owner owner) throws Exception {
        return openDay(owner.user(), clock.today()).toString()
                + ok(owner.user(), get(DEFAULT + "/users/" + owner.user().id()), null);
    }

    private Executable forbidden(Owner victim, TestUser intruder, MockHttpServletRequestBuilder request, Object body) {
        return () -> {
            String before = stored(victim);
            mvc.perform(body == null ? as(intruder, request) : as(intruder, request, body))
                    .andExpect(error(HttpStatus.FORBIDDEN));
            assertEquals(before, stored(victim), "owner's data changed");
        };
    }

    private JsonNode ok(TestUser user, MockHttpServletRequestBuilder request, Object body) throws Exception {
        return read(mvc.perform(body == null ? as(user, request) : as(user, request, body)).andExpect(status().isOk()));
    }

    private static Map<String, Object> task(String name) {
        return Map.of("name", name, "startTime", "12:00", "durationMinutes", 30);
    }

    private static Map<String, Object> task(String name, String id) {
        return Map.of("id", id, "name", name, "startTime", "12:00", "durationMinutes", 30);
    }
}
