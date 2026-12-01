package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.definition.DefaultToolDefinition;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.springframework.ai.tool.execution.ToolExecutionExceptionProcessor;

import com.tom.payment.routinemanager.config.AiClientConfig;
import com.tom.payment.routinemanager.service.BuddyPage;
import com.tom.payment.routinemanager.service.aitools.BuddyToolContext;
import com.tom.payment.routinemanager.service.aitools.BuddyTurn;
import com.tom.payment.routinemanager.service.aitools.BuddyTurnLimitException;

/** Rule: past the tool-call cap a tool throws, and the tool loop lets that end it instead of telling the model (F022). */
class ToolLoopLimitTest {

    @Test
    void theCapThrowsAndOnlyThatExceptionEndsTheLoop() {
        BuddyTurn turn = new BuddyTurn(UUID.randomUUID(), new BuddyPage.Other(), "Other", null, 2);
        ToolContext ctx = new ToolContext(BuddyToolContext.of(turn));
        BuddyToolContext.countToolCall(ctx);
        BuddyToolContext.countToolCall(ctx);
        BuddyTurnLimitException limit = assertThrows(BuddyTurnLimitException.class, () -> BuddyToolContext.countToolCall(ctx));

        ToolExecutionExceptionProcessor processor = AiClientConfig.toolExecutionExceptionProcessor();
        var definition = DefaultToolDefinition.builder().name("t").description("t").inputSchema("{}").build();
        assertThrows(BuddyTurnLimitException.class, () -> processor.process(new ToolExecutionException(definition, limit)));
        assertDoesNotThrow(() -> processor.process(new ToolExecutionException(definition, new IllegalStateException("x"))));
    }
}
