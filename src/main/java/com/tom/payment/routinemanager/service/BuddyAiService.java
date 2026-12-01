package com.tom.payment.routinemanager.service;

import com.tom.payment.routinemanager.dto.ReflectionView;
import com.tom.payment.routinemanager.service.aitools.BuddyTurn;
import com.tom.payment.routinemanager.service.chat.ChatContext;

/**
 * Buddy's AI calls (F022): the one chat and the reflection note. Backed by Gemini or, when
 * {@code spring.ai.active} is false, a mock. Stateless: the system text comes ready-made as a
 * {@link BuddyPrompt} (BuddyContextService) and earlier conversation as a {@link ChatContext}.
 */
public interface BuddyAiService {

    /** One chat turn. Tools record what they change on the {@code turn}; a reply may carry a goal proposal. */
    BuddyReply chat(BuddyPrompt prompt, ChatContext context, String userMessage, BuddyTurn turn);

    /** A short, encouraging note about the day's plan vs reality; may relate it to the user's goals (F013). No tools. */
    String feedback(BuddyPrompt prompt, ReflectionView view);

    /** The morning check-in (F023) from the server-made {@code brief}. No tools. Empty text means "use the template". */
    String checkIn(BuddyPrompt prompt, String brief);
}
