package com.tom.payment.routinemanager.service;

import com.tom.payment.routinemanager.service.chat.ChatContext;

/**
 * Handles the plan chats (default routine and Today). Backed by either the real
 * Gemini-powered implementation or a mock implementation, depending on the
 * "spring.ai.active" property. Implementations are stateless: the system text comes
 * ready-made as a {@link BuddyPrompt} (BuddyContextService) and earlier conversation as
 * {@link ChatContext} (see ChatConversationService).
 * A reply may carry a goal proposal (F013), which the user confirms in the app.
 */
public interface AiChatService {

    BuddyReply chat(BuddyPrompt prompt, ChatContext context, String userMessage);
}
