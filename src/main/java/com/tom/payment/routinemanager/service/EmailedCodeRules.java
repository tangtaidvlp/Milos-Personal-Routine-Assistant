package com.tom.payment.routinemanager.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.model.EmailedCode;

import lombok.RequiredArgsConstructor;

/**
 * Codes sent by email and their limits (F043, F047). Callers must hold the user's row lock (or have
 * just created the user), so parallel requests can't get past the limits.
 */
@Component
@RequiredArgsConstructor
class EmailedCodeRules {

    static final String BAD_CODE = "That code is wrong or has expired.";
    static final String TOO_SOON = "Please wait a minute before asking for a new code.";
    static final String TOO_MANY = "Too many codes were sent. Please try again tomorrow.";

    private static final int CODE_BOUND = 1_000_000; // 6 digits
    private static final int MAX_WRONG_TRIES = 5;
    private static final Duration SEND_COOLDOWN = Duration.ofSeconds(60);
    private static final Duration SEND_WINDOW = Duration.ofHours(24);
    private static final int MAX_SENDS_PER_WINDOW = 10;

    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final BCryptPasswordEncoder codeEncoder = new BCryptPasswordEncoder();

    /** Why no new code may be sent now; empty when one may. */
    Optional<String> sendRefusal(EmailedCode current) {
        Instant now = clock.instant();
        if (isWindowOpen(current, now) && current.getSentCount() >= MAX_SENDS_PER_WINDOW) {
            return Optional.of(TOO_MANY);
        }
        if (current.getSentAt() != null && now.isBefore(current.getSentAt().plus(SEND_COOLDOWN))) {
            return Optional.of(TOO_SOON);
        }
        return Optional.empty();
    }

    /** Replaces the code, counts it as sent and returns the new one. */
    String issue(EmailedCode current, Duration lifetime) {
        Instant now = clock.instant();
        if (!isWindowOpen(current, now)) {
            current.setWindowStartedAt(now);
            current.setSentCount(0);
        }
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(CODE_BOUND));
        current.setCodeHash(codeEncoder.encode(code));
        current.setExpiresAt(now.plus(lifetime));
        current.setFailedAttempts(0);
        current.setSentAt(now);
        current.setSentCount(current.getSentCount() + 1);
        return code;
    }

    /**
     * Uses up the code; 400 when it is wrong or no longer works. The caller's transaction must not roll
     * back on that 400, or the wrong try isn't counted.
     */
    void use(EmailedCode current, String code) {
        if (code == null || current == null || current.getCodeHash() == null
                || !clock.instant().isBefore(current.getExpiresAt())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, BAD_CODE);
        }
        if (!codeEncoder.matches(code, current.getCodeHash())) {
            current.setFailedAttempts(current.getFailedAttempts() + 1);
            if (current.getFailedAttempts() >= MAX_WRONG_TRIES) {
                current.setCodeHash(null);
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, BAD_CODE);
        }
        current.setCodeHash(null);
    }

    private static boolean isWindowOpen(EmailedCode current, Instant now) {
        return current.getWindowStartedAt() != null && now.isBefore(current.getWindowStartedAt().plus(SEND_WINDOW));
    }
}
