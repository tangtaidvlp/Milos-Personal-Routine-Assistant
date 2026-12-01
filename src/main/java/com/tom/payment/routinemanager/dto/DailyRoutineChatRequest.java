package com.tom.payment.routinemanager.dto;

import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Today chat. Only the date is read: Buddy loads the day's saved tasks itself (F021), so a
 * {@code dailyRoutine} sent by the UI is ignored. {@code localTime} is the user's "HH:mm" (F015); optional.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DailyRoutineChatRequest(LocalDate date, String message, String localTime) {
}
