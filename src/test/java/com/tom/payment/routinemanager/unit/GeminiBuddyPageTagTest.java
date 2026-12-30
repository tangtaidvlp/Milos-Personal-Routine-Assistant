package com.tom.payment.routinemanager.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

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

/** The current message goes to the model tagged with its page, so older tags cannot steer it. */
class GeminiBuddyPageTagTest {

    @Test
    void currentMessageIsTaggedWithItsPage() {
        AtomicReference<Prompt> captured = new AtomicReference<>();
        ChatModel fake = prompt -> {
            captured.set(prompt);
            return new ChatResponse(List.of(new Generation(new AssistantMessage("ok"))));
        };
        GeminiBuddyAiService service = new GeminiBuddyAiService(ChatClient.builder(fake),
                new DailyRoutineAiTools(null, null, null, null, null, null),
                new DefaultRoutineAiTools(null, null, null, null, null),
                new ReflectionAiTools(null, null, null, null),
                new BuddyReadTools(null),
                new TodoAiTools(null, null, null, null, null),
                new com.tom.payment.routinemanager.config.ReflectionProperties(true));
        UUID userId = UUID.randomUUID();

        service.chat(new BuddyPrompt(userId, "sys"),
                new ChatContext(null, List.of(new UserMessage("[Today 2026-12-01] add Yoga"))),
                "add Stretching at 07:00",
                new BuddyTurn(userId, new BuddyPage.Other(), "Default routine DAILY", null, 8));

        List<Message> users = captured.get().getInstructions().stream()
                .filter(m -> m.getMessageType() == MessageType.USER).toList();
        assertThat(users.get(users.size() - 1).getText())
                .isEqualTo("[Default routine DAILY] add Stretching at 07:00");
    }
}
