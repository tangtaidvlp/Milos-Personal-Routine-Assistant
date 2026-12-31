package com.tom.payment.routinemanager.service.cronjobs;

import java.time.Clock;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.tom.payment.routinemanager.repository.RefreshTokenRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Deletes expired sessions (refresh tokens), which nothing else removes unless the user signs out. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExpiredSessionCleanupJob {

    private final RefreshTokenRepository refreshTokenRepository;
    private final Clock clock;

    // Shares the daily retention schedule, so there is no extra setting (B021).
    @Scheduled(cron = "${app.activity.retention-cron}")
    @Transactional
    public void deleteExpired() {
        int deleted = refreshTokenRepository.deleteByExpiryDateBefore(clock.instant());
        log.info("Session cleanup removed {} expired refresh token(s)", deleted);
    }
}
