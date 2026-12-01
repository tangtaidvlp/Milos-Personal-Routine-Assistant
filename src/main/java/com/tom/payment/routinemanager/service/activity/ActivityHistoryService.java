package com.tom.payment.routinemanager.service.activity;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.dto.DayOutcomesView;
import com.tom.payment.routinemanager.funcs.DayOutcomeRules;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.DailyTaskRepository;
import com.tom.payment.routinemanager.service.UserTimeService;

import lombok.RequiredArgsConstructor;

/** Reads the plan history (specs/F020-activity-history). Public API for the analytics features (F021, F023). */
@Service
@RequiredArgsConstructor
public class ActivityHistoryService {

    static final int MAX_DAYS = 90;

    private final DailyTaskRepository dailyTaskRepository;
    private final UserTimeService userTimeService;

    /** Outcome of each finished day in the range, up to yesterday and from the account's first day. 400 for a bad range. */
    @Transactional(readOnly = true)
    public DayOutcomesView dayOutcomes(User user, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "from and to are required and from must not be after to");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Range must be at most 90 days");
        }
        LocalDate today = userTimeService.today(user);
        LocalDate firstDay = user.getCreatedAt() == null ? null
                : LocalDate.ofInstant(user.getCreatedAt(), userTimeService.zone(user));
        return DayOutcomeRules.compute(from, to, firstDay, today,
                dailyTaskRepository.findDayTaskRows(user.getId(), from, to));
    }
}
