package com.tom.payment.routinemanager.service;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.config.AiCallProperties;

/**
 * Limits on user-triggered AI calls, per user (B010) and for all users together (B021), in memory: one
 * backend instance, so no shared store. Call {@link #acquire} right before the AI call; over a limit it
 * throws 429 and records nothing.
 */
@Component
public class AiRateLimiter {

    public static final String TOO_FAST = "You're messaging Buddy too fast. Please wait a minute and try again.";
    public static final String DAY_LIMIT = "You've reached today's limit for Buddy. Please try again later.";

    private static final Duration MINUTE = Duration.ofMinutes(1);
    private static final Duration DAY = Duration.ofDays(1);
    private static final Boolean ALL_USERS = Boolean.TRUE;

    private final AiCallProperties.RateLimit limit;
    private final SlidingWindow<UUID> userCalls;
    private final SlidingWindow<Boolean> allCalls;

    public AiRateLimiter(Clock clock, AiCallProperties props) {
        this.limit = props.rateLimit();
        this.userCalls = new SlidingWindow<>(clock, DAY);
        this.allCalls = new SlidingWindow<>(clock, DAY);
    }

    // synchronized: every limit is checked before the call is recorded in any of them
    public synchronized void acquire(UUID userId) {
        if (userCalls.count(userId) >= limit.perDay()) {
            throw refused(DAY_LIMIT);
        }
        if (userCalls.count(userId, MINUTE) >= limit.perMinute()) {
            throw refused(TOO_FAST);
        }
        if (allCalls.count(ALL_USERS) >= limit.globalPerDay()) {
            throw refused(DAY_LIMIT);
        }
        userCalls.add(userId);
        allCalls.add(ALL_USERS);
    }

    private static ResponseStatusException refused(String message) {
        return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, message);
    }
}
