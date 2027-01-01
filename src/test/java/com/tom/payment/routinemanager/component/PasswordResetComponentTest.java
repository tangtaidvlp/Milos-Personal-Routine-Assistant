package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.model.PasswordReset;
import com.tom.payment.routinemanager.repository.PasswordResetRepository;
import com.tom.payment.routinemanager.repository.UserRepository;
import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

import jakarta.servlet.http.Cookie;

/** Flow (F047): a forgotten password is replaced with an emailed code and the key it gives; and every way that is refused. */
class PasswordResetComponentTest extends BaseComponentTest {

    private static final String NEW_PASSWORD = "New-pass-456";
    private static final String BAD_CODE = "That code is wrong or has expired.";
    private static final String BAD_KEY = "This password reset has expired. Please start again.";

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordResetRepository resets;

    // ---------- reset ----------

    @Test
    void theCodeGivesAKeyAndTheKeyChangesThePasswordAndEndsEverySession() throws Exception {
        TestUser user = newUser();
        Cookie phone = session(user);
        Cookie laptop = session(user);
        Cookie stranger = session(newUser());

        request(user.email()).andExpect(status().isNoContent());
        SimpleMailMessage codeMail = mail.sentTo(user.email()).getLast();
        assertEquals("Reset your Milos password", codeMail.getSubject());
        assertTrue(codeMail.getText().contains("5 minutes"));
        String code = latestCode(user.email());
        assertFalse(reset(user).getCodeHash().contains(code));

        String key = key(user.email(), code);
        assertNull(reset(user).getCodeHash());
        assertNotEquals(key, reset(user).getKeyHash());
        login(user.email(), PASSWORD).andExpect(status().isOk()); // nothing has changed yet

        MockHttpServletResponse answer = change(user.email(), key, NEW_PASSWORD).andExpect(status().isNoContent())
                .andReturn().getResponse();
        assertNull(answer.getCookie("refresh_token")); // not signed in by it
        login(user.email(), PASSWORD).andExpect(error(HttpStatus.UNAUTHORIZED));
        login(user.email(), NEW_PASSWORD).andExpect(status().isOk());
        refresh(phone).andExpect(error(HttpStatus.UNAUTHORIZED));
        refresh(laptop).andExpect(error(HttpStatus.UNAUTHORIZED));
        refresh(stranger).andExpect(status().isOk());
        assertEquals("Your Milos password was changed", mail.sentTo(user.email()).getLast().getSubject());
    }

    @Test
    void aResetVerifiesAnUnverifiedEmail() throws Exception {
        String email = uniqueEmail();
        send("register", "email", email, "username", "Ann", "password", PASSWORD).andExpect(status().isCreated());

        request(email);
        change(email, key(email, latestCode(email)), NEW_PASSWORD).andExpect(status().isNoContent());

        login(email, NEW_PASSWORD).andExpect(status().isOk());
    }

    // ---------- the answers don't tell who has an account ----------

    @Test
    void anUnknownEmailGetsTheSameAnswersAndNoMail() throws Exception {
        String unknown = uniqueEmail();
        String known = newUser().email();

        for (String email : new String[] {unknown, known}) {
            assertEquals("", request(email).andExpect(status().isNoContent()).andReturn().getResponse().getContentAsString());
        }
        for (String email : new String[] {unknown, known}) {
            expectRefused(check(email, wrong(latestCode(known))), BAD_CODE);
            expectRefused(change(email, "no-key", NEW_PASSWORD), BAD_KEY);
        }
        request(null).andExpect(status().isNoContent());
        assertTrue(mail.sentTo(unknown).isEmpty());
    }

    @Test
    void overASendLimitNothingIsSentAndTheAnswerIsTheSame() throws Exception {
        TestUser user = newUser();
        request(user.email());
        String first = latestCode(user.email());

        clock.advance(Duration.ofSeconds(59));
        request(user.email()).andExpect(status().isNoContent());
        assertEquals(1, resetMails(user));
        key(user.email(), first); // the first code still works

        for (int i = 0; i < 11; i++) {
            clock.advance(Duration.ofMinutes(1));
            request(user.email()).andExpect(status().isNoContent());
        }
        assertEquals(10, resetMails(user));

        clock.advance(Duration.ofHours(24));
        request(user.email());
        assertEquals(11, resetMails(user));
    }

    // ---------- code ----------

    @Test
    void aCodeWorksForFiveMinutesAndOnce() throws Exception {
        TestUser intime = newUser();
        TestUser late = newUser();
        request(intime.email());
        request(late.email());

        clock.advance(Duration.ofMinutes(5).minusSeconds(1));
        key(intime.email(), latestCode(intime.email()));
        expectRefused(check(intime.email(), latestCode(intime.email())), BAD_CODE);
        clock.advance(Duration.ofSeconds(1));
        expectRefused(check(late.email(), latestCode(late.email())), BAD_CODE);
    }

    @Test
    void fiveWrongTriesUseUpTheCode() throws Exception {
        TestUser user = newUser();
        request(user.email());
        String code = latestCode(user.email());

        expectRefused(check(user.email(), null), BAD_CODE);
        for (int i = 0; i < 5; i++) {
            expectRefused(check(user.email(), wrong(code)), BAD_CODE);
        }

        assertEquals(5, reset(user).getFailedAttempts());
        expectRefused(check(user.email(), code), BAD_CODE);
    }

    @Test
    void aReplacedCodeAndAnotherUsersCodeAreRefused() throws Exception {
        TestUser user = newUser();
        TestUser other = newUser();
        request(user.email());
        String first = latestCode(user.email());
        clock.advance(Duration.ofSeconds(60));
        request(user.email());
        String second = latestCode(user.email());

        if (!first.equals(second)) {
            expectRefused(check(user.email(), first), BAD_CODE);
        }
        expectRefused(check(other.email(), second), BAD_CODE);
        key(user.email(), second);
    }

    // ---------- key ----------

    @Test
    void aKeyWorksForFiveMinutesAndOnceAndForItsUserOnly() throws Exception {
        TestUser user = newUser();
        TestUser late = newUser();
        request(user.email());
        request(late.email());
        String key = key(user.email(), latestCode(user.email()));
        String lateKey = key(late.email(), latestCode(late.email()));

        for (String wrongKey : new String[] {null, "", latestCode(user.email()), lateKey}) {
            expectRefused(change(user.email(), wrongKey, NEW_PASSWORD), BAD_KEY);
        }
        clock.advance(Duration.ofMinutes(5).minusSeconds(1));
        change(user.email(), key, NEW_PASSWORD).andExpect(status().isNoContent());
        expectRefused(change(user.email(), key, "Third-pass-789"), BAD_KEY);
        login(user.email(), NEW_PASSWORD).andExpect(status().isOk());

        clock.advance(Duration.ofSeconds(1));
        expectRefused(change(late.email(), lateKey, NEW_PASSWORD), BAD_KEY);
        login(late.email(), PASSWORD).andExpect(status().isOk());
    }

    @Test
    void aRefusedPasswordKeepsTheKey() throws Exception {
        TestUser user = newUser();
        request(user.email());
        String key = key(user.email(), latestCode(user.email()));

        for (String tooShort : new String[] {null, "        ", "Short-1"}) {
            expectRefused(change(user.email(), key, tooShort), "Password must be at least 8 characters.");
        }
        expectRefused(change(user.email(), key, "a".repeat(73)), "Password is too long.");

        change(user.email(), key, NEW_PASSWORD).andExpect(status().isNoContent());
    }

    // ---------- helpers ----------

    private void expectRefused(ResultActions result, String message) throws Exception {
        JsonNode body = read(result.andExpect(error(HttpStatus.BAD_REQUEST)));
        assertEquals(message, body.get("message").asText());
    }

    private static String wrong(String code) {
        return "%06d".formatted((Integer.parseInt(code) + 1) % 1_000_000);
    }

    private static String uniqueEmail() {
        return "reset-" + UUID.randomUUID().toString().substring(0, 8) + "@example.test";
    }

    private PasswordReset reset(TestUser user) {
        return resets.findById(users.findByEmail(user.email()).orElseThrow().getId()).orElseThrow();
    }

    private long resetMails(TestUser user) {
        List<SimpleMailMessage> sent = mail.sentTo(user.email());
        return sent.stream().filter(message -> "Reset your Milos password".equals(message.getSubject())).count();
    }

    /** Signs in on one more device; returns its session cookie. */
    private Cookie session(TestUser user) throws Exception {
        return login(user.email(), PASSWORD).andExpect(status().isOk()).andReturn().getResponse().getCookie("refresh_token");
    }

    private ResultActions refresh(Cookie session) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").cookie(session));
    }

    private ResultActions login(String email, String password) throws Exception {
        return send("login", "email", email, "password", password);
    }

    private ResultActions request(String email) throws Exception {
        return send("password-reset", "email", email);
    }

    private ResultActions check(String email, String code) throws Exception {
        return send("password-reset/code", "email", email, "code", code);
    }

    private String key(String email, String code) throws Exception {
        return read(check(email, code).andExpect(status().isOk())).get("resetKey").asText();
    }

    private ResultActions change(String email, String key, String newPassword) throws Exception {
        return send("password-reset/password", "email", email, "resetKey", key, "newPassword", newPassword);
    }

    /** Posts the name/value pairs; a null value is sent as JSON null. */
    private ResultActions send(String endpoint, String... fields) throws Exception {
        Map<String, String> payload = new HashMap<>();
        for (int i = 0; i < fields.length; i += 2) {
            payload.put(fields[i], fields[i + 1]);
        }
        return mvc.perform(post("/api/v1/auth/" + endpoint).contentType(MediaType.APPLICATION_JSON)
                .content(body(payload)));
    }
}
