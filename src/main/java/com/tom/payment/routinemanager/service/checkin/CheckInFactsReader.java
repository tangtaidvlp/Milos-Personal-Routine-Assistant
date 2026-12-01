package com.tom.payment.routinemanager.service.checkin;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tom.payment.routinemanager.dto.DayOutcomesView;
import com.tom.payment.routinemanager.funcs.CheckInFacts;
import com.tom.payment.routinemanager.funcs.CheckInFacts.TaskAt;
import com.tom.payment.routinemanager.funcs.CheckInRules;
import com.tom.payment.routinemanager.model.NoticedItem;
import com.tom.payment.routinemanager.model.NoticedStatus;
import com.tom.payment.routinemanager.model.PersonalGoal;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.DailyRoutineRepository;
import com.tom.payment.routinemanager.repository.NoticedItemRepository;
import com.tom.payment.routinemanager.service.PersonalGoalService;
import com.tom.payment.routinemanager.service.UserTimeService;
import com.tom.payment.routinemanager.service.activity.ActivityHistoryService;

import lombok.RequiredArgsConstructor;

/**
 * Reads what a check-in is about (F023, research R4) in one read-only transaction: today's tasks are lazy
 * and the check-in runs outside any request transaction. Never creates a row.
 */
@Service
@RequiredArgsConstructor
public class CheckInFactsReader {

    private final ActivityHistoryService historyService;
    private final DailyRoutineRepository dailyRoutineRepository;
    private final NoticedItemRepository noticedRepository;
    private final PersonalGoalService goalService;
    private final UserTimeService userTimeService;

    @Transactional(readOnly = true)
    public CheckInFacts read(User user, LocalDate today, LocalDate lastVisit) {
        LocalDate createdOn = user.getCreatedAt() == null ? null
                : LocalDate.ofInstant(user.getCreatedAt(), userTimeService.zone(user));
        DayOutcomesView yesterday = historyService.dayOutcomes(user, today.minusDays(1), today.minusDays(1));
        List<TaskAt> todayTasks = dailyRoutineRepository.findByUserAndDate(user, today)
                .map(r -> r.getTasks().stream().map(t -> new TaskAt(t.getName(), t.getStartTime())).toList())
                .orElse(List.of());
        List<String> noticed = noticedRepository.findByUserIdAndStatusOrderByNoticedOnDescIdAsc(user.getId(), NoticedStatus.ACTIVE)
                .stream().map(NoticedItem::getText).toList();
        List<String> goals = goalService.list(user.getId()).stream().map(PersonalGoal::getGoal).toList();
        return CheckInRules.facts(today, createdOn, lastVisit, yesterday, todayTasks, noticed, goals);
    }
}
