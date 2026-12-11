package com.tom.payment.routinemanager.service.cronjobs;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.tom.payment.routinemanager.repository.ActivityRecordRepository;
import com.tom.payment.routinemanager.repository.AppEventRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Deletes activity records and app events older than the retention window (specs/F020-activity-history, FR-010). */
@Slf4j
@Component
@RequiredArgsConstructor
public class ActivityRetentionJob {

    private final ActivityRecordRepository repository;
    private final AppEventRepository appEventRepository;
    private final Clock clock;

    @Value("${app.activity.retention-days}")
    private int retentionDays;

    @Scheduled(cron = "${app.activity.retention-cron}")
    @Transactional
    public void deleteExpired() {
        Instant cutoff = clock.instant().minus(Duration.ofDays(retentionDays));
        int deleted = repository.deleteByOccurredAtBefore(cutoff);
        int deletedEvents = appEventRepository.deleteByOccurredAtBefore(cutoff);
        log.info("Activity retention removed {} record(s) and {} app event(s) older than {} days", deleted, deletedEvents, retentionDays);
    }
}
