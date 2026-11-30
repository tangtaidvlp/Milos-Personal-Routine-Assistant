package com.tom.payment.routinemanager.service;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import com.tom.payment.routinemanager.service.aitools.BuddyToolContext;
import com.tom.payment.routinemanager.service.aitools.GoalProposalTool;
import com.tom.payment.routinemanager.service.chat.ChatContext;

/**
 * Gemini-backed Buddy for the Personal Target page (specs/.done.F013-personal-goals research R11).
 * The client comes from its own prototype builder with no default tools, so the plan tools
 * registered by {@link GeminiAiChatService} never reach this chat; each call adds only
 * {@link GoalProposalTool}, which never writes.
 */
@Service
@ConditionalOnProperty(name = "spring.ai.active", havingValue = "true")
public class GeminiPersonalTargetAiService implements PersonalTargetAiService {

    private final ChatClient chatClient;
    private final PersonalGoalService goalService;

    public GeminiPersonalTargetAiService(ChatClient.Builder chatBuilder, PersonalGoalService goalService) {
        // ChatClient.Builder is a prototype bean: this builder shares no tools with the plan chat.
        this.chatClient = chatBuilder.build();
        this.goalService = goalService;
    }

    @Override
    public BuddyReply chat(BuddyPrompt prompt, ChatContext context, String userMessage) {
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
