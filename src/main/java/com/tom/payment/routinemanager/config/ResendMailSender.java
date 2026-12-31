package com.tom.payment.routinemanager.config;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.mail.MailSendException;
import org.springframework.mail.MailSender;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import lombok.extern.slf4j.Slf4j;

/**
 * Sends mail through Resend's HTTPS API (prod), in place of SMTP. Stops the start without a key or
 * sender; compose passes unset variables as blank.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.mail.resend.enabled", havingValue = "true")
public class ResendMailSender implements MailSender {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final RestClient restClient;

    public ResendMailSender(@Value("${app.mail.resend.url:https://api.resend.com/emails}") String url,
                            @Value("${app.mail.resend.api-key}") String apiKey,
                            @Value("${app.mail.from}") String from) {
        if (!StringUtils.hasText(apiKey) || !StringUtils.hasText(from)) {
            throw new IllegalStateException("RESEND_API_KEY and MAIL_FROM must be set");
        }
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
        requestFactory.setReadTimeout(TIMEOUT);
        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .baseUrl(url)
                .defaultHeaders(headers -> headers.setBearerAuth(apiKey))
                .build();
    }

    @Override
    public void send(SimpleMailMessage... messages) {
        for (SimpleMailMessage message : messages) {
            try {
                restClient.post()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of(
                                "from", message.getFrom(),
                                "to", message.getTo(),
                                "subject", message.getSubject(),
                                "text", message.getText()))
                        .retrieve()
                        .toBodilessEntity();
            } catch (RestClientResponseException e) {
                // Status only: the body may repeat the address.
                int status = e.getStatusCode().value();
                log.error("Resend refused an email with HTTP status {}", status);
                throw new MailSendException("Resend refused the email with HTTP status " + status);
            } catch (RestClientException e) {
                throw new MailSendException("Could not reach Resend");
            }
        }
    }
}
