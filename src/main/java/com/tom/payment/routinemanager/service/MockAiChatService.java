package com.tom.payment.routinemanager.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import com.tom.payment.routinemanager.service.chat.ChatContext;

/**
 * Mock implementation used when Gemini/AI is disabled, so no Spring AI
 * beans need to be present or injected.
 */
@Service
@ConditionalOnProperty(name = "spring.ai.active", havingValue = "false", matchIfMissing = true)
public class MockAiChatService implements AiChatService {

    @Override
    public BuddyReply chat(BuddyPrompt prompt, ChatContext context, String userMessage) {
        return BuddyReply.text("Mock response for user " + prompt.userId() + ": " + userMessage);
    }
}
