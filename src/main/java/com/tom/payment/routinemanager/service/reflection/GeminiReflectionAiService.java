package com.tom.payment.routinemanager.service.reflection;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import com.tom.payment.routinemanager.dto.ReflectionView;
import com.tom.payment.routinemanager.service.BuddyPrompt;
import com.tom.payment.routinemanager.service.BuddyReply;
import com.tom.payment.routinemanager.service.PersonalGoalService;
import com.tom.payment.routinemanager.service.aitools.BuddyToolContext;
import com.tom.payment.routinemanager.service.aitools.GoalProposalTool;
import com.tom.payment.routinemanager.service.aitools.ReflectionAiTools;
import com.tom.payment.routinemanager.service.chat.ChatContext;

/**
 * Gemini-backed Buddy for reflections (specs/.done.F007-reflection research R4/R5).
 * Two clients from prototype builders: chat has ONLY the reflection tools, so it can
 * never change the plan; feedback has no tools at all.
 */
@Service
@ConditionalOnProperty(name = "spring.ai.active", havingValue = "true")
public class GeminiReflectionAiService implements ReflectionAiService {

    private final ChatClient chatClient;
    private final ChatClient feedbackClient;
    private final PersonalGoalService goalService;

    public GeminiReflectionAiService(ChatClient.Builder chatBuilder,
                                     ChatClient.Builder feedbackBuilder,
                                     ReflectionAiTools reflectionAiTools,
                                     PersonalGoalService goalService) {
        // ChatClient.Builder is a prototype bean: each parameter is a fresh builder, so these
        // clients share no tools with GeminiAiChatService (which holds the plan tools).
        this.chatClient = chatBuilder.defaultTools(reflectionAiTools).build();
        this.feedbackClient = feedbackBuilder.build();
        this.goalService = goalService;
    }

    @Override
    public String feedback(BuddyPrompt prompt, ReflectionView view) {
        return feedbackClient.prompt()
                .system(prompt.systemText())
                .user("Write the note for " + view.date())
                .call()
                .content();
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
