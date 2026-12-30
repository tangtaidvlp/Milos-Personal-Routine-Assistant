package com.tom.payment.routinemanager.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.model.EmailVerification;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.EmailVerificationRepository;

import lombok.RequiredArgsConstructor;

/**
 * Email codes and their limits (F043). Callers must hold the user's row lock (or have just created
 * the user), so parallel requests can't get past the limits.
 */
@Service
@RequiredArgsConstructor
public class EmailVerificationService {

    static final String BAD_CODE = "That code is wrong or has expired.";
    static final String TOO_SOON = "Please wait a minute before asking for a new code.";
    static final String TOO_MANY = "Too many codes were sent. Please try again tomorrow.";

    private static final int CODE_BOUND = 1_000_000; // 6 digits
    private static final Duration CODE_LIFETIME = Duration.ofMinutes(15);
    private static final int MAX_WRONG_TRIES = 5;
    private static final Duration SEND_COOLDOWN = Duration.ofSeconds(60);
    private static final Duration SEND_WINDOW = Duration.ofHours(24);
    private static final int MAX_SENDS_PER_WINDOW = 5;

    private final EmailVerificationRepository repository;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final BCryptPasswordEncoder codeEncoder = new BCryptPasswordEncoder();

    /** Replaces the user's code and emails the new one; 429 when over a limit. */
    @Transactional
    public void sendCode(User user) {
        Instant now = clock.instant();
        EmailVerification verification = repository.findById(user.getId())
                .orElseGet(() -> new EmailVerification(user.getId()));

        if (verification.getWindowStartedAt() == null
                || !now.isBefore(verification.getWindowStartedAt().plus(SEND_WINDOW))) {
            verification.setWindowStartedAt(now);
            verification.setSentCount(0);
        }
        if (verification.getSentCount() >= MAX_SENDS_PER_WINDOW) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, TOO_MANY);
        }
        if (verification.getSentAt() != null && now.isBefore(verification.getSentAt().plus(SEND_COOLDOWN))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, TOO_SOON);
        }

        String code = String.format(Locale.ROOT, "%06d", random.nextInt(CODE_BOUND));
        verification.setCodeHash(codeEncoder.encode(code));
        verification.setExpiresAt(now.plus(CODE_LIFETIME));
        verification.setFailedAttempts(0);
        verification.setSentAt(now);
        verification.setSentCount(verification.getSentCount() + 1);
        repository.save(verification);

        events.publishEvent(new VerificationCodeIssuedEvent(user.getId(), user.getEmail(), code));
    }

    /** Uses up the code; 400 when it is wrong or no longer works. The wrong try is kept despite the 400. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public void useCode(User user, String code) {
        EmailVerification verification = repository.findById(user.getId()).orElse(null);
        if (code == null || verification == null || verification.getCodeHash() == null
                || !clock.instant().isBefore(verification.getExpiresAt())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, BAD_CODE);
        }
        if (!codeEncoder.matches(code, verification.getCodeHash())) {
            verification.setFailedAttempts(verification.getFailedAttempts() + 1);
            if (verification.getFailedAttempts() >= MAX_WRONG_TRIES) {
                verification.setCodeHash(null);
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, BAD_CODE);
        }
        verification.setCodeHash(null);
    }
}
