package com.tom.payment.routinemanager.service.aitools;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.tom.payment.routinemanager.dto.TodoRef;
import com.tom.payment.routinemanager.service.BuddyPage;
import com.tom.payment.routinemanager.service.PersonalGoalService;

/**
 * State of one chat message (F022), handed to the tools through the tool context: what they
 * changed, the goal proposal tool, and how many tool calls are left. One instance per message.
 */
public class BuddyTurn {

    private final UUID userId;
    private final BuddyPage page;
    private final String pageLabel;
    private final GoalProposalTool goalTool;
    private final int maxToolCalls;
    private final List<BuddyChange> changes = new ArrayList<>();
    private final Map<UUID, TodoRef> todoDeletion = new LinkedHashMap<>();
    private int toolCalls;

    public BuddyTurn(UUID userId, BuddyPage page, String pageLabel, PersonalGoalService goals, int maxToolCalls) {
        this.userId = userId;
        this.page = page;
        this.pageLabel = pageLabel;
        this.goalTool = new GoalProposalTool(userId, goals);
        this.maxToolCalls = maxToolCalls;
    }

    public UUID userId() {
        return userId;
    }

    public BuddyPage page() {
        return page;
    }

    public String pageLabel() {
        return pageLabel;
    }

    public GoalProposalTool goalTool() {
        return goalTool;
    }

    public synchronized void record(BuddyChange change) {
        changes.add(change);
    }

    public synchronized List<BuddyChange> changes() {
        return List.copyOf(changes);
    }

    /** The changes without repeats of the same (scope, date, routine type), in first-change order. */
    public synchronized List<BuddyChange> changeScopes() {
        Set<List<Object>> seen = new LinkedHashSet<>();
        List<BuddyChange> result = new ArrayList<>();
        for (BuddyChange c : changes) {
            if (seen.add(List.of(c.scope(), String.valueOf(c.date()), String.valueOf(c.routineType())))) {
                result.add(c);
            }
        }
        return result;
    }

    /** To-dos the user is asked to delete (F030). Nothing is deleted here. */
    public synchronized void proposeTodoDeletion(List<TodoRef> todos) {
        todos.forEach(todo -> todoDeletion.putIfAbsent(todo.id(), todo));
    }

    public synchronized List<TodoRef> todoDeletion() {
        return List.copyOf(todoDeletion.values());
    }

    /** Counts one tool call; false once the message is past {@code maxToolCalls}. */
    public synchronized boolean allowToolCall() {
        return ++toolCalls <= maxToolCalls;
    }
}
