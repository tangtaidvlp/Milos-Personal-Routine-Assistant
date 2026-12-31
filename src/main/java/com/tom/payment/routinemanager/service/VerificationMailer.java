package com.tom.payment.routinemanager.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSender;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import lombok.extern.slf4j.Slf4j;

/**
 * Emails a verification code after commit, off the request thread, so a slow or failing mail service
 * can't slow or fail a sign-up.
 */
@Slf4j
@Component
public class VerificationMailer {

    private final MailSender mailSender;
    private final String from;

    public VerificationMailer(MailSender mailSender, @Value("${app.mail.from}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCodeIssued(VerificationCodeIssuedEvent event) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(event.email());
        message.setSubject("Verify your email for Milos");
        message.setText("""
                Your verification code is %s

                It works for 15 minutes.

                If you didn't sign up, ignore this email.
                """.formatted(event.code()));
        try {
            mailSender.send(message);
        } catch (MailException e) {
            // Class only: the exception message may contain the address.
            log.error("Could not send the verification email to user {}: {}",
                    event.userId(), e.getClass().getSimpleName());
        }
    }
}
