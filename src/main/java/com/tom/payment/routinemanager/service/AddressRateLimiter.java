package com.tom.payment.routinemanager.service;

import java.time.Clock;
import java.time.Duration;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.config.AuthRateLimitProperties;

/**
 * Limits on password checks, password resets and sign-ups of one client address (B021), in memory. Over a limit it
 * throws 429 and records nothing.
 */
@Component
public class AddressRateLimiter {

    static final String TOO_MANY_ATTEMPTS = "Too many sign-in attempts. Please wait 15 minutes and try again.";
    static final String TOO_MANY_RESETS = "Too many attempts. Please wait 15 minutes and try again.";
    static final String TOO_MANY_SIGN_UPS = "Too many new accounts from your network. Please try again tomorrow.";

    private final AuthRateLimitProperties limit;
    // shortcut: keyed on the exact address, so a client with many (an IPv6 /64) gets a limit for each;
    // key on the /64 if that is abused.
    private final SlidingWindow<String> passwordChecks;
    private final SlidingWindow<String> passwordResets;
    private final SlidingWindow<String> signUps;

    public AddressRateLimiter(Clock clock, AuthRateLimitProperties limit) {
        this.limit = limit;
        this.passwordChecks = new SlidingWindow<>(clock, Duration.ofMinutes(15));
        this.passwordResets = new SlidingWindow<>(clock, Duration.ofMinutes(15));
        this.signUps = new SlidingWindow<>(clock, Duration.ofDays(1));
    }

    public void checkPassword(String address) {
        if (!passwordChecks.tryAdd(address, limit.passwordChecksPer15Minutes())) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, TOO_MANY_ATTEMPTS);
        }
    }

    /** Counted apart from sign-ins: who forgot the password has often used those up. Same limit. */
    public void resetPassword(String address) {
        if (!passwordResets.tryAdd(address, limit.passwordChecksPer15Minutes())) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, TOO_MANY_RESETS);
        }
    }

    public void signUp(String address) {
        if (!signUps.tryAdd(address, limit.signUpsPerDay())) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, TOO_MANY_SIGN_UPS);
        }
    }
}
