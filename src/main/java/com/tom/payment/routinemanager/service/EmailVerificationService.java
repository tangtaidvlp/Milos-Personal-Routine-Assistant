package com.tom.payment.routinemanager.service;

import java.time.Duration;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.model.EmailVerification;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.EmailVerificationRepository;

import lombok.RequiredArgsConstructor;

/** Email verification codes (F043). Callers must hold the user's row lock, see {@link EmailedCodeRules}. */
@Service
@RequiredArgsConstructor
public class EmailVerificationService {

    private static final Duration CODE_LIFETIME = Duration.ofMinutes(15);

    private final EmailVerificationRepository repository;
    private final EmailedCodeRules codeRules;
    private final ApplicationEventPublisher events;

    /** Replaces the user's code and emails the new one; 429 when over a limit. */
    @Transactional
    public void sendCode(User user) {
        EmailVerification verification = repository.findById(user.getId())
                .orElseGet(() -> new EmailVerification(user.getId()));
        codeRules.sendRefusal(verification).ifPresent(message -> {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, message);
        });
        String code = codeRules.issue(verification, CODE_LIFETIME);
        repository.save(verification);

        events.publishEvent(new AccountMailEvent(user.getId(), user.getEmail(), "Verify your email for Milos", """
                Your verification code is %s

                It works for %d minutes.

                If you didn't sign up, ignore this email.
                """.formatted(code, CODE_LIFETIME.toMinutes())));
    }

    /** Uses up the code; 400 when it is wrong or no longer works. The wrong try is kept despite the 400. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public void useCode(User user, String code) {
        codeRules.use(repository.findById(user.getId()).orElse(null), code);
    }
}
