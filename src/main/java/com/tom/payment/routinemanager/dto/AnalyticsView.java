package com.tom.payment.routinemanager.dto;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

import com.tom.payment.routinemanager.dto.DayOutcomesView.Status;

/** Usage analytics for the last 7 or 30 finished days (specs/F025-usage-analytics/contracts/analytics-api.md). */
public record AnalyticsView(LocalDate from, LocalDate to, int finishedDays, Integer completionRate,
        Integer previousCompletionRate, int done, int dropped, int noPlanDays, int appUseDays, List<Day> days,
        List<Dropped> mostDropped, List<Done> alwaysDone, Weekday bestWeekday, Weekday hardestWeekday) {

    public record Day(LocalDate date, Status status, int done, int dropped) {
    }

    public record Dropped(String name, int dropped, int planned) {
    }

    public record Done(String name, int planned) {
    }

    public record Weekday(DayOfWeek day, int completionRate) {
    }
}
