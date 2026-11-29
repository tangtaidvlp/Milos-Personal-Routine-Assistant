package com.tom.payment.routinemanager.service.cronjobs;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.tom.payment.routinemanager.funcs.UserZoneRules;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.UserRepository;
import com.tom.payment.routinemanager.service.DailyRoutineService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Creates today's plan for users whose local day has started (specs/F020-activity-history). Runs every
 * 15 minutes; per time zone, only users still missing today's plan are touched, so a repeat run does nothing.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DailyTaskSpawningJob {

    private final UserRepository userRepository;
    private final DailyRoutineService dailyRoutineService;
    private final Clock clock;

    @Scheduled(cron = "${app.plan-sweep.cron}")
    public void spawnDailyRoutine() {
        for (String zone : userRepository.findDistinctTimeZones()) {
            LocalDate today = UserZoneRules.today(clock, zone);
            spawn(userRepository.findWithoutRoutineInZone(zone, today), today);
        }
        LocalDate serverToday = UserZoneRules.today(clock, null);
        spawn(userRepository.findWithoutRoutineAndZone(serverToday), serverToday);
    }

    private void spawn(List<User> users, LocalDate today) {
        for (User user : users) {
            try {
                // Weekday vs weekend template is chosen in DefaultRoutineService.resolveTemplateFor.
                dailyRoutineService.spawnDailyRoutineForUser(user, today);
            } catch (Exception e) {
                log.warn("Could not create the daily routine of user {} for {}: {}", user.getId(), today, e.toString());
            }
        }
    }
}
