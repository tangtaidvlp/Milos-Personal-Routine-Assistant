package com.tom.payment.routinemanager.support;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/** Keeps every email instead of sending it; {@code failing} makes the next sends fail like a dead SMTP server. */
public class RecordingMailSender extends JavaMailSenderImpl {

    private final List<SimpleMailMessage> sent = new CopyOnWriteArrayList<>();
    private volatile boolean failing;

    @Override
    public void send(SimpleMailMessage... messages) {
        if (failing) {
            throw new MailSendException("SMTP is down");
        }
        sent.addAll(Arrays.asList(messages));
    }

    public List<SimpleMailMessage> sentTo(String email) {
        return sent.stream().filter(message -> email.equals(message.getTo()[0])).toList();
    }

    public void fail() {
        failing = true;
    }

    public void recover() {
        failing = false;
    }
}
