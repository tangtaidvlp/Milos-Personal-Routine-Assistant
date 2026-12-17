package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.funcs.LessonRules;

/** Text and limit rules of self lessons (specs/F029-self-lessons). */
class LessonRulesTest {

    @Test
    void textIsTrimmed() {
        assertEquals("Sleep early", LessonRules.normalize("  Sleep early \n"));
    }

    @Test
    void nullAndBlankAreRefused() {
        assertEquals("Lesson is required.", assertThrows(IllegalArgumentException.class, () -> LessonRules.normalize(null)).getMessage());
        assertEquals("Lesson is required.", assertThrows(IllegalArgumentException.class, () -> LessonRules.normalize("   ")).getMessage());
    }

    @Test
    void thousandCharactersPassAndOneMoreIsRefused() {
        assertEquals(1000, LessonRules.normalize(" " + "a".repeat(1000) + " ").length());
        assertEquals("Lesson must be 1000 characters or fewer.",
                assertThrows(IllegalArgumentException.class, () -> LessonRules.normalize("a".repeat(1001))).getMessage());
    }

    @Test
    void limitMessageNamesTheCap() {
        assertEquals("You can have up to 100 lessons.", LessonRules.limitReached(100));
    }
}
