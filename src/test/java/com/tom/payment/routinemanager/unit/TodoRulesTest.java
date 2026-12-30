package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.dto.TodoRequest;
import com.tom.payment.routinemanager.funcs.TodoRules;
import com.tom.payment.routinemanager.model.TodoPriority;
import com.tom.payment.routinemanager.model.TodoStep;

class TodoRulesTest {

    @Test
    void textIsTrimmedAndOptionalFieldsStayEmpty() {
        TodoRules.Content content = TodoRules.normalize(request("  Buy milk ", "  ", null, null, null));

        assertEquals("Buy milk", content.title());
        assertNull(content.notes());
        assertNull(content.priority());
        assertNull(content.durationMinutes());
        assertEquals(List.of(), content.steps());
    }

    @Test
    void valuesAtTheLimitsAreAccepted() {
        TodoRules.Content content = TodoRules.normalize(request("t".repeat(255), "n".repeat(1000), "LOW", 1440,
                Collections.nCopies(50, new TodoRequest.Step(" " + "s".repeat(255) + " ", null))));

        assertEquals(TodoPriority.LOW, content.priority());
        assertEquals(50, content.steps().size());
        assertEquals(new TodoStep("s".repeat(255), false), content.steps().get(0));
        assertEquals(1, TodoRules.normalize(request("a", null, null, 1, null)).durationMinutes());
    }

    @Test
    void invalidInputIsRefusedWithItsMessage() {
        refused(TodoRules.TITLE_REQUIRED, request(null, null, null, null, null));
        refused(TodoRules.TITLE_REQUIRED, request("   ", null, null, null, null));
        refused(TodoRules.TITLE_TOO_LONG, request("t".repeat(256), null, null, null, null));
        refused(TodoRules.NOTES_TOO_LONG, request("a", "n".repeat(1001), null, null, null));
        refused(TodoRules.BAD_PRIORITY, request("a", null, "URGENT", null, null));
        refused(TodoRules.BAD_DURATION, request("a", null, null, 0, null));
        refused(TodoRules.BAD_DURATION, request("a", null, null, 1441, null));
        refused(TodoRules.TOO_MANY_STEPS,
                request("a", null, null, null, Collections.nCopies(51, new TodoRequest.Step("s", false))));
        refused(TodoRules.STEP_REQUIRED, request("a", null, null, null, List.of(new TodoRequest.Step(" ", false))));
        refused(TodoRules.STEP_REQUIRED, request("a", null, null, null, Collections.singletonList(null)));
        refused(TodoRules.STEP_TOO_LONG,
                request("a", null, null, null, List.of(new TodoRequest.Step("s".repeat(256), false))));
    }

    private static void refused(String message, TodoRequest request) {
        assertEquals(message,
                assertThrows(IllegalArgumentException.class, () -> TodoRules.normalize(request)).getMessage());
    }

    private static TodoRequest request(String title, String notes, String priority, Integer minutes,
            List<TodoRequest.Step> steps) {
        return new TodoRequest(title, notes, null, priority, minutes, null, steps);
    }
}
