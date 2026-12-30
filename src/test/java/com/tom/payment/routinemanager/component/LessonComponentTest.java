package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.funcs.LessonRules;
import com.tom.payment.routinemanager.model.Lesson;
import com.tom.payment.routinemanager.repository.LessonRepository;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

/** Flow: a user keeps self lessons (F029, contracts/lessons-api.md). Text rules' edge cases are in unit/LessonRulesTest. */
class LessonComponentTest extends BaseComponentTest {

    private static final int CAP = 100;

    @Autowired
    private LessonRepository lessonRepository;

    @Test
    void createdLessonIsTrimmedStoredAndListedNewestFirst() throws Exception {
        TestUser user = newUser("lessons");
        JsonNode created = read(createLesson(user, "  Plan the night before ").andExpect(status().isCreated()));
        assertEquals("Plan the night before", created.get("text").asText());
        Lesson stored = lessonRepository.findById(UUID.fromString(created.get("id").asText())).orElseThrow();
        assertEquals(user.id(), stored.getUserId());
        assertEquals("Plan the night before", stored.getText());

        clock.advance(Duration.ofMinutes(1));
        createLesson(user, "Walk after lunch").andExpect(status().isCreated());
        JsonNode list = read(mvc.perform(as(user, get(lessonsUrl(user.id())))).andExpect(status().isOk()));
        assertEquals(CAP, list.get("limit").asInt());
        assertEquals("Walk after lunch", list.at("/lessons/0/text").asText());
        assertEquals("Plan the night before", list.at("/lessons/1/text").asText());
    }

    @Test
    void updateChangesTextAndDeleteRemovesTheLesson() throws Exception {
        TestUser user = newUser("lessons");
        String id = read(createLesson(user, "Old").andExpect(status().isCreated())).get("id").asText();

        clock.advance(Duration.ofMinutes(1));
        JsonNode updated = read(mvc.perform(as(user, put(lessonUrl(user.id(), id)), Map.of("text", " New "))).andExpect(status().isOk()));
        assertEquals("New", updated.get("text").asText());
        assertTrue(OffsetDateTime.parse(updated.get("updatedAt").asText()).isAfter(OffsetDateTime.parse(updated.get("createdAt").asText())));

        mvc.perform(as(user, delete(lessonUrl(user.id(), id)))).andExpect(status().isNoContent());
        assertEquals(0, lessonRepository.countByUserId(user.id()));
    }

    @Test
    void invalidTextIsRefusedAndNothingIsStored() throws Exception {
        TestUser user = newUser("lessons");
        createLesson(user, "   ").andExpect(error(HttpStatus.BAD_REQUEST));
        createLesson(user, "x".repeat(LessonRules.TEXT_MAX + 1)).andExpect(error(HttpStatus.BAD_REQUEST));
        assertEquals(0, lessonRepository.countByUserId(user.id()));
    }

    @Test
    void anotherUsersLessonIsNotFoundAndTheirPathIsForbidden() throws Exception {
        TestUser owner = newUser("lessons");
        TestUser other = newUser("lessons");
        String id = read(createLesson(owner, "Mine").andExpect(status().isCreated())).get("id").asText();

        mvc.perform(as(other, put(lessonUrl(other.id(), id)), Map.of("text", "Stolen"))).andExpect(error(HttpStatus.NOT_FOUND));
        mvc.perform(as(other, delete(lessonUrl(other.id(), id)))).andExpect(error(HttpStatus.NOT_FOUND));
        mvc.perform(as(other, get(lessonsUrl(owner.id())))).andExpect(error(HttpStatus.FORBIDDEN));
        assertEquals("Mine", lessonRepository.findById(UUID.fromString(id)).orElseThrow().getText());
    }

    @Test
    void lessonAfterTheCapIsRefused() throws Exception {
        TestUser user = newUser("lessons");
        for (int i = 0; i < CAP; i++) {
            Lesson lesson = new Lesson();
            lesson.setUserId(user.id());
            lesson.setText("Lesson " + i);
            lesson.setCreatedAt(OffsetDateTime.now(clock));
            lesson.setUpdatedAt(OffsetDateTime.now(clock));
            lessonRepository.save(lesson);
        }
        JsonNode refused = read(createLesson(user, "One too many").andExpect(error(HttpStatus.CONFLICT)));
        assertEquals(LessonRules.limitReached(CAP), refused.get("message").asText());
        assertEquals(CAP, lessonRepository.countByUserId(user.id()));
    }

    private ResultActions createLesson(TestUser user, String text) throws Exception {
        return mvc.perform(as(user, post(lessonsUrl(user.id())), Map.of("text", text)));
    }

    private static String lessonsUrl(UUID userId) {
        return "/api/v1/users/" + userId + "/lessons";
    }

    private static String lessonUrl(UUID userId, String lessonId) {
        return lessonsUrl(userId) + "/" + lessonId;
    }
}
