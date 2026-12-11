package com.tom.payment.routinemanager.service;


import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import com.tom.payment.routinemanager.dto.ReflectionComparison;
import com.tom.payment.routinemanager.dto.ReflectionView;
import com.tom.payment.routinemanager.funcs.BuddyPageLabel;
import com.tom.payment.routinemanager.funcs.TimeOfDay;
import com.tom.payment.routinemanager.service.aitools.BuddyToolContext;
import com.tom.payment.routinemanager.service.aitools.BuddyTurn;
import com.tom.payment.routinemanager.service.aitools.DailyRoutineAiTools;
import com.tom.payment.routinemanager.service.chat.ChatContext;

import lombok.RequiredArgsConstructor;

/**
 * Used when AI is off: an echo chat, a deterministic kind note, and one command for the e2e journey:
 * {@code add <name> at HH:mm} on the Today page adds a 30 minute task through the real tool.
 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "spring.ai.active", havingValue = "false", matchIfMissing = true)
public class MockBuddyAiService implements BuddyAiService {

    private static final Pattern ADD = Pattern.compile("^add (.{1,100}) at (\\d{2}:\\d{2})$", Pattern.CASE_INSENSITIVE);

    private final DailyRoutineAiTools dailyRoutineAiTools;

    @Override
    public BuddyReply chat(BuddyPrompt prompt, ChatContext context, String userMessage, BuddyTurn turn) {
        Matcher add = ADD.matcher(userMessage.trim());
        if (turn.page() instanceof BuddyPage.Today today && add.matches() && TimeOfDay.parse(add.group(2)).isPresent()) {
            ToolContext toolContext = new ToolContext(BuddyToolContext.of(turn));
            String result = dailyRoutineAiTools.addDailyTasks(toolContext, today.date().toString(), List.of(
                    new DailyRoutineAiTools.DailyTaskInput(add.group(1), "", add.group(2), 30, false, null, null)));
            return BuddyReply.text(turn.changes().isEmpty() ? result : "Added " + add.group(1) + " at " + add.group(2) + ".");
        }
        return BuddyReply.text("Mock Buddy (" + BuddyPageLabel.of(turn.page(), null) + "): " + userMessage);
    }

    @Override
    public String checkIn(BuddyPrompt prompt, String brief) {
        return "";
    }

    @Override
    public String feedback(BuddyPrompt prompt, ReflectionView view) {
        ReflectionComparison c = view.comparison();
        ReflectionComparison.Counts n = c.counts();
        StringBuilder note = new StringBuilder();

        if (n.asPlanned() + n.changed() > 0) {
            note.append("Nice work today: you showed up for ")
                    .append(n.asPlanned() + n.changed()).append(" of your planned tasks");
            note.append(n.asPlanned() > 0 ? ", and " + n.asPlanned() + " went just as planned. " : ". ");
        } else if (n.unplanned() > 0) {
            note.append("Today took its own path, and you still made time for ")
                    .append(n.unplanned()).append(" thing(s) that mattered. ");
        } else {
            note.append("Taking a moment to look back on your day is already a great step. ");
        }

        List<String> ideas = new ArrayList<>();
        if (n.skipped() > 0) {
            ideas.add("you could try giving one skipped task a smaller, easier slot tomorrow");
        }
        if (c.actualMinutes() > c.plannedMinutes() + 30) {
            ideas.add("you could leave a little extra buffer between tasks");
        }
        if (n.unplanned() > 0 && ideas.size() < 2) {
            ideas.add("you could keep a small open slot for the unexpected");
        }
        if (!ideas.isEmpty()) {
            note.append("If you like, ").append(String.join(", and ", ideas.subList(0, Math.min(2, ideas.size())))).append(". ");
        }
        note.append("Every day is a fresh start. Keep it up!");
        return note.toString();
    }
}
