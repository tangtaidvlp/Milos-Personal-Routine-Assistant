package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;

import com.sun.net.httpserver.HttpServer;
import com.tom.payment.routinemanager.config.ResendMailSender;

class ResendMailSenderTest {

    private HttpServer server;
    private int status = 200;
    private String authorization;
    private String body;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/emails", exchange -> {
            authorization = exchange.getRequestHeaders().getFirst("Authorization");
            body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void postsTheMessageWithTheBearerKey() {
        sender("test-key").send(message());

        assertEquals("Bearer test-key", authorization);
        assertTrue(body.contains("\"from\":\"no-reply@example.com\""), body);
        assertTrue(body.contains("\"to\":[\"someone@example.com\"]"), body);
        assertTrue(body.contains("\"subject\":\"Hello\""), body);
        assertTrue(body.contains("\"text\":\"Code 123456\""), body);
    }

    @Test
    void aRefusalFailsWithoutTheAddress() {
        status = 403;

        MailSendException refused = assertThrows(MailSendException.class,
                () -> sender("test-key").send(message()));

        assertTrue(refused.getMessage().contains("403"), refused.getMessage());
        assertFalse(refused.getMessage().contains("someone@example.com"), refused.getMessage());
    }

    @Test
    void aBlankApiKeyStopsTheStart() {
        assertThrows(IllegalStateException.class, () -> sender(" "));
    }

    private ResendMailSender sender(String apiKey) {
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/emails";
        return new ResendMailSender(url, apiKey, "no-reply@example.com");
    }

    private static SimpleMailMessage message() {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom("no-reply@example.com");
        message.setTo("someone@example.com");
        message.setSubject("Hello");
        message.setText("Code 123456");
        return message;
    }
}
