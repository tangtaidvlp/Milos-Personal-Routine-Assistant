package com.tom.payment.routinemanager.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Morning check-in limits ({@code app.buddy.check-in.*}, F023).
 *
 * @param claimTimeout a PENDING claim older than this is treated as abandoned and can be taken over
 * @param maxAttempts  AI tries per user per local day (min 1)
 */
@ConfigurationProperties("app.buddy.check-in")
public record CheckInProperties(Duration claimTimeout, Integer maxAttempts) {

    public CheckInProperties {
        claimTimeout = claimTimeout == null ? Duration.ofMinutes(2) : claimTimeout;
        maxAttempts = maxAttempts == null ? 3 : maxAttempts;
        if (claimTimeout.isNegative() || claimTimeout.isZero()) {
            throw new IllegalArgumentException("app.buddy.check-in.claim-timeout must be positive");
        }
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("app.buddy.check-in.max-attempts must be >= 1");
        }
    }
}
