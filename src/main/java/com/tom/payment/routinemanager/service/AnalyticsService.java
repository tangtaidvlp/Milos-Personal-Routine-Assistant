package com.tom.payment.routinemanager.service;

import java.time.LocalDate;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tom.payment.routinemanager.dto.AnalyticsView;
import com.tom.payment.routinemanager.dto.DayOutcomesView;
import com.tom.payment.routinemanager.funcs.AnalyticsRules;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.AppEventRepository;
import com.tom.payment.routinemanager.service.activity.ActivityHistoryService;

import lombok.RequiredArgsConstructor;

/** Usage analytics (specs/F025-usage-analytics). Read only. */
@Service
@RequiredArgsConstructor
public class AnalyticsService {

    private final ActivityHistoryService historyService;
    private final AppEventRepository appEventRepository;
    private final UserTimeService userTimeService;

    /** The {@code days} finished days before today, compared with the same number of days before them. */
    @Transactional(readOnly = true)
    public AnalyticsView analytics(User user, int days) {
        LocalDate today = userTimeService.today(user);
        LocalDate from = today.minusDays(days);
        DayOutcomesView current = historyService.dayOutcomes(user, from, today.minusDays(1));
        DayOutcomesView previous = historyService.dayOutcomes(user, from.minusDays(days), from.minusDays(1));
        int appUseDays = appEventRepository.countAppOpenedDays(user.getId(), current.from(), current.to());
        return AnalyticsRules.compute(current, previous, appUseDays);
    }
}
