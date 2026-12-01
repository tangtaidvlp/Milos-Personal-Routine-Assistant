package com.tom.payment.routinemanager.service.cronjobs;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.tom.payment.routinemanager.funcs.UserZoneRules;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.UserRepository;
import com.tom.payment.routinemanager.service.noticed.NoticedItemService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Checks each user's history once per local day (specs/F021-buddy-shared-context, R6). Runs every 15
 * minutes; per time zone only users not yet checked today are touched, so a repeat run does nothing and a
 * failed user is retried on the next run.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NoticedItemsJob {

    private final UserRepository userRepository;
    private final NoticedItemService noticedItems;
    private final Clock clock;

    @Scheduled(cron = "${app.noticed.cron}")
    public void checkUsers() {
        for (String zone : userRepository.findDistinctTimeZones()) {
            LocalDate today = UserZoneRules.today(clock, zone);
            check(userRepository.findToCheckInZone(zone, today), today);
        }
        LocalDate serverToday = UserZoneRules.today(clock, null);
        check(userRepository.findToCheckWithoutZone(serverToday), serverToday);
    }

    private void check(List<User> users, LocalDate today) {
        for (User user : users) {
            try {
                noticedItems.check(user, today);
            } catch (Exception e) {
                log.warn("Noticed-items check failed for user {} on {}: {}", user.getId(), today, e.toString());
            }
        }
    }
}
