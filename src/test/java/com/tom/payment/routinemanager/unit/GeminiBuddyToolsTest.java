package com.tom.payment.routinemanager.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;

import com.tom.payment.routinemanager.config.ReflectionProperties;
import com.tom.payment.routinemanager.service.BuddyPage;
import com.tom.payment.routinemanager.service.BuddyPrompt;
import com.tom.payment.routinemanager.service.GeminiBuddyAiService;
import com.tom.payment.routinemanager.service.aitools.BuddyReadTools;
import com.tom.payment.routinemanager.service.aitools.BuddyTurn;
import com.tom.payment.routinemanager.service.aitools.DailyRoutineAiTools;
import com.tom.payment.routinemanager.service.aitools.DefaultRoutineAiTools;
import com.tom.payment.routinemanager.service.aitools.ReflectionAiTools;
import com.tom.payment.routinemanager.service.aitools.TodoAiTools;
import com.tom.payment.routinemanager.service.chat.ChatContext;

/** Rule: Buddy gets the reflection tools only while Reflection is on (F024). */
class GeminiBuddyToolsTest {

    private static final List<String> REFLECTION_TOOLS =
            List.of("getReflection", "addReflectionTasks", "updateReflectionTasks", "deleteReflectionTasks");

    @Test
    void reflectionToolsAreSentOnlyWhileOn() {
        assertThat(toolNames(false)).doesNotContainAnyElementsOf(REFLECTION_TOOLS).contains("getDayPlan", "addDailyTasks", "listTodos", "proposeTodoDeletion");
        assertThat(toolNames(true)).contains(REFLECTION_TOOLS.toArray(String[]::new)).contains("getDayPlan");
    }

    private static List<String> toolNames(boolean reflectionEnabled) {
        AtomicReference<Prompt> captured = new AtomicReference<>();
        ChatModel fake = new ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                captured.set(prompt);
                return new ChatResponse(List.of(new Generation(new AssistantMessage("ok"))));
            }

            @Override
            public ChatOptions getOptions() {
                return ToolCallingChatOptions.builder().build();
            }
        };
        GeminiBuddyAiService service = new GeminiBuddyAiService(ChatClient.builder(fake),
                new DailyRoutineAiTools(null, null, null, null, null, null),
                new DefaultRoutineAiTools(null, null, null, null, null),
                new ReflectionAiTools(null, null, null, null),
                new BuddyReadTools(null),
                new TodoAiTools(null, null, null, null, null),
                new ReflectionProperties(reflectionEnabled));
        UUID userId = UUID.randomUUID();
        service.chat(new BuddyPrompt(userId, "sys"), new ChatContext(null, List.of()), "hi",
                new BuddyTurn(userId, new BuddyPage.Other(), "Other", null, 8));
        return ((ToolCallingChatOptions) captured.get().getOptions()).getToolCallbacks().stream()
                .map(t -> t.getToolDefinition().name()).toList();
    }
}
