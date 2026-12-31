package com.tom.payment.routinemanager.service.aitools;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

/**
 * Buddy's read-only tools (F022): the saved data of a day or the daily routine that
 * is not the page in view, so Buddy can use the task ids. They never create a row.
 */
@Service
@RequiredArgsConstructor
public class BuddyReadTools {

    private final BuddyReadService readService;

    @Tool(description = "Read the user's saved plan for a date (task ids, names, times, completed). Use it before changing a day that is not the page in view.")
    public String getDayPlan(ToolContext toolContext, @ToolParam(description = "The date in yyyy-MM-dd format") String date) {
        BuddyToolContext.countToolCall(toolContext);
        UUID userId = BuddyToolContext.userIdOrNull(toolContext);
        if (userId == null) {
            return BuddyToolContext.NO_USER;
        }
        try {
            return readService.dayPlan(userId, LocalDate.parse(date));
        } catch (Exception e) {
            return "Not done: " + e.getMessage() + ".";
        }
    }

    @Tool(description = "Read the user's daily routine, the default routine every new day is copied from (task ids, names, times). "
            + "Use it before changing it when it is not the page in view.")
    public String getDefaultRoutine(ToolContext toolContext) {
        BuddyToolContext.countToolCall(toolContext);
        UUID userId = BuddyToolContext.userIdOrNull(toolContext);
        if (userId == null) {
            return BuddyToolContext.NO_USER;
        }
        try {
            return readService.dailyRoutine(userId);
        } catch (Exception e) {
            return "Not done: the daily routine couldn't be read.";
        }
    }
}
