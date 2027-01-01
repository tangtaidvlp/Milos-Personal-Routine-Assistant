package com.tom.payment.routinemanager.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Limits per client address ({@code app.auth.rate-limit}, B021).
 *
 * @param passwordChecksPer15Minutes sign-in, email verification and new-code requests together (min 1);
 *                                   password reset calls have the same limit, counted apart (F047)
 * @param signUpsPerDay              sign-ups in the last 24 hours (min 1)
 */
@ConfigurationProperties("app.auth.rate-limit")
public record AuthRateLimitProperties(Integer passwordChecksPer15Minutes, Integer signUpsPerDay) {

    public AuthRateLimitProperties {
        passwordChecksPer15Minutes = passwordChecksPer15Minutes == null ? 10 : passwordChecksPer15Minutes;
        signUpsPerDay = signUpsPerDay == null ? 5 : signUpsPerDay;
        if (passwordChecksPer15Minutes < 1) {
            throw new IllegalArgumentException("app.auth.rate-limit.password-checks-per-15-minutes must be >= 1");
        }
        if (signUpsPerDay < 1) {
            throw new IllegalArgumentException("app.auth.rate-limit.sign-ups-per-day must be >= 1");
        }
    }
}
