package com.tom.payment.routinemanager.service;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import com.tom.payment.routinemanager.service.aitools.BuddyToolContext;
import com.tom.payment.routinemanager.service.aitools.DailyRoutineAiTools;
import com.tom.payment.routinemanager.service.aitools.DefaultRoutineAiTools;
import com.tom.payment.routinemanager.service.aitools.GoalProposalTool;
import com.tom.payment.routinemanager.service.chat.ChatContext;

import lombok.extern.slf4j.Slf4j;

/**
 * Wires the Gemini ChatClient with our @Tool-annotated tool beans and sends the plan chats.
 *
 * <p>Stateless: there is no chat-memory advisor. The system text is built by BuddyContextService and
 * earlier conversation comes in as a {@link ChatContext} built from the database by
 * ChatConversationService. The signed-in user reaches the tools through the tool context, never the model.
 */
@Slf4j
@Service
@Primary
@ConditionalOnProperty(name = "spring.ai.active", havingValue = "true")
public class GeminiAiChatService implements AiChatService {

    private final ChatClient chatClient;
    private final PersonalGoalService goalService;

    public GeminiAiChatService(
            ChatClient.Builder chatClientBuilder,
            DefaultRoutineAiTools defaultRoutineAiTools,
            DailyRoutineAiTools dailyRoutineAiTools,
            PersonalGoalService goalService) {
        log.info("Initializing GeminiAiChatService with Gemini ChatClient and AI tools.");
        this.chatClient = chatClientBuilder.defaultTools(defaultRoutineAiTools, dailyRoutineAiTools).build();
        this.goalService = goalService;
    }

    @Override
    public BuddyReply chat(BuddyPrompt prompt, ChatContext context, String userMessage) {
        // F013: a per-call tool that can only propose goal changes (research R4, R5).
        GoalProposalTool proposals = new GoalProposalTool(prompt.userId(), goalService);
        String content = chatClient.prompt()
                .system(prompt.systemText())
                .messages(context.recentMessages())
                .user(userMessage)
                .tools(proposals)
                .toolContext(BuddyToolContext.of(prompt.userId()))
                .call()
                .content();
        return new BuddyReply(content, proposals.proposal().orElse(null));
    }
}
