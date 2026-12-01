package com.tom.payment.routinemanager.service.cronjobs;

import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.tom.payment.routinemanager.repository.ActivityRecordRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Deletes activity records older than the retention window (specs/F020-activity-history, FR-010). */
@Slf4j
@Component
@RequiredArgsConstructor
public class ActivityRetentionJob {

    private final ActivityRecordRepository repository;
    private final Clock clock;

    @Value("${app.activity.retention-days}")
    private int retentionDays;

    @Scheduled(cron = "${app.activity.retention-cron}")
    @Transactional
    public void deleteExpired() {
        int deleted = repository.deleteByOccurredAtBefore(clock.instant().minus(Duration.ofDays(retentionDays)));
        log.info("Activity retention removed {} record(s) older than {} days", deleted, retentionDays);
    }
}
