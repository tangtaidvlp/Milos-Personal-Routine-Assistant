package com.tom.payment.routinemanager.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.dto.ChangeForgottenPasswordRequest;
import com.tom.payment.routinemanager.dto.PasswordResetCodeRequest;
import com.tom.payment.routinemanager.dto.PasswordResetKeyResponse;
import com.tom.payment.routinemanager.model.PasswordReset;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.PasswordResetRepository;
import com.tom.payment.routinemanager.repository.RefreshTokenRepository;
import com.tom.payment.routinemanager.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * Forgotten password (F047): an emailed code gives a key, the key allows one new password. No answer
 * tells whether the email has an account.
 */
@Service
@RequiredArgsConstructor
public class PasswordResetService {

    static final String BAD_KEY = "This password reset has expired. Please start again.";

    private static final Duration CODE_LIFETIME = Duration.ofMinutes(5);
    private static final Duration KEY_LIFETIME = Duration.ofMinutes(5);
    private static final int KEY_BYTES = 32;

    private final UserRepository userRepository;
    private final PasswordResetRepository passwordResetRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final EmailedCodeRules codeRules;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    /** Emails a code. Does nothing for an unknown email or over a send limit: a refusal would show the account exists. */
    @Transactional
    public void sendCode(String email) {
        User user = lockUser(email).orElse(null);
        if (user == null) {
            return;
        }
        PasswordReset reset = passwordResetRepository.findById(user.getId())
                .orElseGet(() -> new PasswordReset(user.getId()));
        if (codeRules.sendRefusal(reset).isPresent()) {
            return;
        }
        String code = codeRules.issue(reset, CODE_LIFETIME);
        passwordResetRepository.save(reset);

        events.publishEvent(new AccountMailEvent(user.getId(), user.getEmail(), "Reset your Milos password", """
                Your password reset code is %s

                It works for %d minutes. Never share it.

                If you didn't ask for it, ignore this email. Your password stays the same.
                """.formatted(code, CODE_LIFETIME.toMinutes())));
    }

    /** Swaps the right code for a key; 400 when the code is wrong or no longer works. */
    @Transactional(noRollbackFor = ResponseStatusException.class) // keeps the count of wrong codes
    public PasswordResetKeyResponse checkCode(PasswordResetCodeRequest request) {
        PasswordReset reset = lockReset(request.email());
        codeRules.use(reset, request.code());

        byte[] keyBytes = new byte[KEY_BYTES];
        random.nextBytes(keyBytes);
        String key = Base64.getUrlEncoder().withoutPadding().encodeToString(keyBytes);
        reset.setKeyHash(encoder.encode(key));
        reset.setKeyExpiresAt(clock.instant().plus(KEY_LIFETIME));
        return new PasswordResetKeyResponse(key);
    }

    /** Sets the new password, ends every session and tells the owner by email; 400 for a bad password or key. */
    @Transactional
    public void changePassword(ChangeForgottenPasswordRequest request) {
        // First, so that a password we refuse doesn't use up the key.
        AuthenticationService.requireValidPassword(request.newPassword());
        PasswordReset reset = lockReset(request.email());
        if (reset == null || !isKeyValid(reset, request.resetKey())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, BAD_KEY);
        }
        reset.setKeyHash(null);

        User user = userRepository.findById(reset.getUserId()).orElseThrow();
        user.setPasswordHash(encoder.encode(request.newPassword()));
        user.setEmailVerified(true); // the emailed code proved the address
        refreshTokenRepository.deleteByUserId(user.getId());

        events.publishEvent(new AccountMailEvent(user.getId(), user.getEmail(), "Your Milos password was changed", """
                Your password was just changed and every device was signed out.

                If this wasn't you, choose "Forgot your password?" on the sign-in page right away.
                """));
    }

    private boolean isKeyValid(PasswordReset reset, String key) {
        return key != null && reset.getKeyHash() != null
                && clock.instant().isBefore(reset.getKeyExpiresAt())
                && encoder.matches(key, reset.getKeyHash());
    }

    /** The reset of this email's user, whose row stays locked until the transaction ends; null when there is none. */
    private PasswordReset lockReset(String email) {
        return lockUser(email).flatMap(user -> passwordResetRepository.findById(user.getId())).orElse(null);
    }

    private Optional<User> lockUser(String email) {
        return userRepository.findIdByEmail(email).flatMap(userRepository::findLockedById);
    }
}
