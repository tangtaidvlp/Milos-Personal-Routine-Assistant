package com.tom.payment.routinemanager.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import com.tom.payment.routinemanager.config.ReflectionProperties;
import com.tom.payment.routinemanager.dto.ReflectionView;
import com.tom.payment.routinemanager.funcs.BuddyPageLabel;
import com.tom.payment.routinemanager.service.aitools.BuddyReadTools;
import com.tom.payment.routinemanager.service.aitools.BuddyToolContext;
import com.tom.payment.routinemanager.service.aitools.BuddyTurn;
import com.tom.payment.routinemanager.service.aitools.DailyRoutineAiTools;
import com.tom.payment.routinemanager.service.aitools.DefaultRoutineAiTools;
import com.tom.payment.routinemanager.service.aitools.ReflectionAiTools;
import com.tom.payment.routinemanager.service.aitools.TodoAiTools;
import com.tom.payment.routinemanager.service.chat.ChatContext;

import lombok.extern.slf4j.Slf4j;

/**
 * Gemini-backed Buddy (F022). One ChatClient with no default system text and no default tools:
 * each request passes exactly what it needs, so the chat has every tool and the note has none.
 * The signed-in user and the message's turn reach the tools through the tool context, never the model.
 */
@Slf4j
@Service
@Primary
@ConditionalOnProperty(name = "spring.ai.active", havingValue = "true")
public class GeminiBuddyAiService implements BuddyAiService {

    private final ChatClient chatClient;
    private final DailyRoutineAiTools dailyRoutineAiTools;
    private final DefaultRoutineAiTools defaultRoutineAiTools;
    private final ReflectionAiTools reflectionAiTools;
    private final BuddyReadTools buddyReadTools;
    private final TodoAiTools todoAiTools;
    private final ReflectionProperties reflectionProperties;

    public GeminiBuddyAiService(ChatClient.Builder chatClientBuilder,
                                DailyRoutineAiTools dailyRoutineAiTools,
                                DefaultRoutineAiTools defaultRoutineAiTools,
                                ReflectionAiTools reflectionAiTools,
                                BuddyReadTools buddyReadTools,
                                TodoAiTools todoAiTools,
                                ReflectionProperties reflectionProperties) {
        log.info("Initializing GeminiBuddyAiService with Gemini ChatClient.");
        this.chatClient = chatClientBuilder.build();
        this.dailyRoutineAiTools = dailyRoutineAiTools;
        this.defaultRoutineAiTools = defaultRoutineAiTools;
        this.reflectionAiTools = reflectionAiTools;
        this.buddyReadTools = buddyReadTools;
        this.todoAiTools = todoAiTools;
        this.reflectionProperties = reflectionProperties;
    }

    @Override
    public BuddyReply chat(BuddyPrompt prompt, ChatContext context, String userMessage, BuddyTurn turn) {
        // F024: while Reflection is off Buddy gets no reflection tool at all.
        List<Object> tools = new ArrayList<>(List.of(dailyRoutineAiTools, defaultRoutineAiTools, buddyReadTools,
                todoAiTools, turn.goalTool()));
        if (reflectionProperties.enabled()) {
            tools.add(reflectionAiTools);
        }
        String content = chatClient.prompt()
                .system(prompt.systemText())
                .messages(context.recentMessages())
                .user(BuddyPageLabel.tag(turn.pageLabel(), userMessage))
                .tools(tools.toArray())
                .toolContext(BuddyToolContext.of(turn))
                .call()
                .content();
        return new BuddyReply(content, turn.goalTool().proposal().orElse(null));
    }

    @Override
    public String feedback(BuddyPrompt prompt, ReflectionView view) {
        return chatClient.prompt()
                .system(prompt.systemText())
                .user("Write the note for " + view.date())
                .call()
                .content();
    }

    @Override
    public String checkIn(BuddyPrompt prompt, String brief) {
        String content = chatClient.prompt()
                .system(prompt.systemText())
                .user(brief)
                .call()
                .content();
        return content == null ? "" : content;
    }
}
