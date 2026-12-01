package com.tom.payment.routinemanager.service.aitools;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import com.tom.payment.routinemanager.model.DefaultRoutine;

import lombok.RequiredArgsConstructor;

/**
 * Buddy's read-only tools (F022): the saved data of a day or a default routine that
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

    @Tool(description = "Read a default routine (task ids, names, times). DAILY is the weekday routine, WEEKEND the weekend one. "
            + "Use it before changing a default routine that is not the page in view.")
    public String getDefaultRoutine(ToolContext toolContext, @ToolParam(description = "DAILY or WEEKEND") String type) {
        BuddyToolContext.countToolCall(toolContext);
        UUID userId = BuddyToolContext.userIdOrNull(toolContext);
        if (userId == null) {
            return BuddyToolContext.NO_USER;
        }
        try {
            return readService.defaultRoutine(userId, DefaultRoutine.RoutineTypeEnum.valueOf(type.trim().toUpperCase()));
        } catch (Exception e) {
            return "Not done: type must be DAILY or WEEKEND.";
        }
    }
}
