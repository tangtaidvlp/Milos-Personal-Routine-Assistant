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
 * Sends account emails after commit, off the request thread, so a slow or failing mail service
 * can't slow or fail the request.
 */
@Slf4j
@Component
public class AccountMailer {

    private final MailSender mailSender;
    private final String from;

    public AccountMailer(MailSender mailSender, @Value("${app.mail.from}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAccountMail(AccountMailEvent event) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(event.email());
        message.setSubject(event.subject());
        message.setText(event.text());
        try {
            mailSender.send(message);
        } catch (MailException e) {
            // Class only: the exception message may contain the address.
            log.error("Could not send the email \"{}\" to user {}: {}",
                    event.subject(), event.userId(), e.getClass().getSimpleName());
        }
    }
}
