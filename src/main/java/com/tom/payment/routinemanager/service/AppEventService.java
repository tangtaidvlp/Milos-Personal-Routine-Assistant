package com.tom.payment.routinemanager.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tom.payment.routinemanager.model.AppEvent;
import com.tom.payment.routinemanager.model.AppEventKind;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.AppEventRepository;

import lombok.RequiredArgsConstructor;

/** Stores usage events (specs/F025-usage-analytics). */
@Service
@RequiredArgsConstructor
public class AppEventService {

    static final Duration APP_OPENED_GAP = Duration.ofMinutes(30);

    private final AppEventRepository repository;
    private final UserTimeService userTimeService;
    private final Clock clock;

    /** Stores the event with the user's local date and time; an {@code APP_OPENED} within 30 minutes of the last one is skipped. */
    @Transactional
    public void record(User user, AppEventKind kind) {
        Instant now = clock.instant();
        if (kind == AppEventKind.APP_OPENED
                && repository.existsByUserIdAndKindAndOccurredAtAfter(user.getId(), kind, now.minus(APP_OPENED_GAP))) {
            return;
        }
        ZonedDateTime local = now.atZone(userTimeService.zone(user));
        AppEvent event = new AppEvent();
        event.setUserId(user.getId());
        event.setKind(kind);
        event.setOccurredAt(now);
        event.setLocalDate(local.toLocalDate());
        event.setLocalTime(local.toLocalTime());
        repository.save(event);
    }
}
