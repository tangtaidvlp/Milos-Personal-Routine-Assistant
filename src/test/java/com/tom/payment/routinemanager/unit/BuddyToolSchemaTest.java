package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;

import com.tom.payment.routinemanager.service.aitools.BuddyReadTools;
import com.tom.payment.routinemanager.service.aitools.BuddyToolContext;
import com.tom.payment.routinemanager.service.aitools.DailyRoutineAiTools;
import com.tom.payment.routinemanager.service.aitools.DefaultRoutineAiTools;
import com.tom.payment.routinemanager.service.aitools.GoalProposalTool;
import com.tom.payment.routinemanager.service.aitools.ReflectionAiTools;
import com.tom.payment.routinemanager.service.aitools.TodoAiTools;

/** Rule: the model never names the user, and tools fail closed without one (F021 FR-005, research R1). */
class BuddyToolSchemaTest {

    @Test
    void noToolInputSchemaHasAUserId() {
        ToolCallback[] all = concat(
                ToolCallbacks.from(new DailyRoutineAiTools(null, null, null, null, null, null)),
                ToolCallbacks.from(new DefaultRoutineAiTools(null, null, null, null, null)),
                ToolCallbacks.from(new ReflectionAiTools(null, null, null, null)),
                ToolCallbacks.from(new BuddyReadTools(null)),
                ToolCallbacks.from(new TodoAiTools(null, null, null, null, null)),
                ToolCallbacks.from(new GoalProposalTool(UUID.randomUUID(), null)));
        assertEquals(21, all.length);
        assertEquals(21, java.util.Arrays.stream(all).map(t -> t.getToolDefinition().name()).distinct().count());
        assertTrue(java.util.Arrays.stream(all).anyMatch(t -> t.getToolDefinition().name().equals("copyRoutineToDay")));
        for (ToolCallback tool : all) {
            String schema = tool.getToolDefinition().inputSchema();
            assertFalse(schema.toLowerCase().contains("userid"), tool.getToolDefinition().name());
            assertFalse(schema.toLowerCase().contains("toolcontext"), tool.getToolDefinition().name());
        }
    }

    @Test
    void taskAddAndUpdateToolDescriptionsMentionCategory() {
        ToolCallback[] all = concat(
                ToolCallbacks.from(new DailyRoutineAiTools(null, null, null, null, null, null)),
                ToolCallbacks.from(new DefaultRoutineAiTools(null, null, null, null, null)));
        for (String name : new String[] {"addDefaultRoutineTasks", "updateDefaultRoutineTasks", "addDailyTasks", "updateDailyTasks"}) {
            String description = java.util.Arrays.stream(all).map(ToolCallback::getToolDefinition)
                    .filter(d -> d.name().equals(name)).findFirst().orElseThrow().description();
            assertTrue(description.toLowerCase().contains("category"), name);
        }
    }

    @Test
    void theUserComesFromTheContextOnly() {
        UUID id = UUID.randomUUID();
        assertEquals(id, BuddyToolContext.userId(new ToolContext(BuddyToolContext.of(id))));

        Map<String, Object> nullValue = new HashMap<>();
        nullValue.put(BuddyToolContext.USER_ID, null);
        for (ToolContext bad : new ToolContext[] {null, new ToolContext(Map.of()), new ToolContext(nullValue),
                new ToolContext(Map.of(BuddyToolContext.USER_ID, "not-a-uuid")),
                new ToolContext(Map.of(BuddyToolContext.USER_ID, id.toString()))}) {
            assertThrows(IllegalStateException.class, () -> BuddyToolContext.userId(bad));
            assertTrue(BuddyToolContext.userIdOrNull(bad) == null);
        }
    }

    private static ToolCallback[] concat(ToolCallback[]... parts) {
        return java.util.Arrays.stream(parts).flatMap(java.util.Arrays::stream).toArray(ToolCallback[]::new);
    }
}
