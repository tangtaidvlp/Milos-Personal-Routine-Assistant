package com.tom.payment.routinemanager.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.JsonNode;
import com.tom.payment.routinemanager.model.EmailVerification;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.EmailVerificationRepository;
import com.tom.payment.routinemanager.repository.UserRepository;
import com.tom.payment.routinemanager.support.BaseComponentTest;

/** Flow (F043): sign up, get a code by email, enter it and get in; and every way a code or a sign-in is refused. */
class EmailVerificationComponentTest extends BaseComponentTest {

    private static final String NOT_VERIFIED = "Please verify your email to sign in.";
    private static final String BAD_CODE = "That code is wrong or has expired.";
    private static final String BAD_EMAIL = "Please enter a valid email address.";
    private static final String SHORT_PASSWORD = "Password must be at least 8 characters.";
    private static final String TOO_SOON = "Please wait a minute before asking for a new code.";
    private static final String TOO_MANY = "Too many codes were sent. Please try again tomorrow.";

    @Autowired
    private UserRepository users;

    @Autowired
    private EmailVerificationRepository verifications;

    // ---------- verify ----------

    @Test
    void signingUpMailsACodeAndTheCodeVerifiesAndSignsIn() throws Exception {
        String email = uniqueEmail();
        String answer = register(email, PASSWORD).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        assertEquals(1, mail.sentTo(email).size());
        SimpleMailMessage message = mail.sentTo(email).getFirst();
        assertEquals("Verify your email for Milos", message.getSubject());
        assertEquals("Milos <no-reply@localhost>", message.getFrom());
        assertTrue(message.getText().contains("15 minutes"));
        assertTrue(message.getText().contains("If you didn't sign up, ignore this email."));
        String code = latestCode(email);
        assertFalse(answer.contains(code));
        assertFalse(user(email).isEmailVerified());
        assertFalse(verification(email).getCodeHash().contains(code));

        JsonNode refused = read(login(email, PASSWORD).andExpect(error(HttpStatus.FORBIDDEN)));
        assertEquals(NOT_VERIFIED, refused.get("message").asText());

        MvcResult result = verify(email, PASSWORD, code).andExpect(status().isOk()).andReturn();
        JsonNode body = json.readTree(result.getResponse().getContentAsString());
        assertFalse(body.get("accessToken").asText().isBlank());
        assertEquals(email, body.at("/user/email").asText());
        assertNotNull(result.getResponse().getCookie("refresh_session"));
        assertTrue(user(email).isEmailVerified());
        assertNull(verification(email).getCodeHash());

        login(email, PASSWORD).andExpect(status().isOk());
        // Already verified: the password alone signs in, and no further code is sent.
        verify(email, PASSWORD, code).andExpect(status().isOk());
        sendCode(email, PASSWORD).andExpect(status().isNoContent());
        assertEquals(1, mail.sentTo(email).size());
    }

    @Test
    void aWrongOrMissingCodeIsRefusedAndAWrongOneIsCounted() throws Exception {
        String email = signedUp();

        expectBadCode(verify(email, PASSWORD, wrong(latestCode(email))));
        expectBadCode(verify(email, PASSWORD, null));

        assertEquals(1, verification(email).getFailedAttempts());
        assertFalse(user(email).isEmailVerified());
    }

    @Test
    void aCodeWorksForFifteenMinutes() throws Exception {
        String intime = signedUp();
        String late = signedUp();

        clock.advance(Duration.ofMinutes(15).minusSeconds(1));
        verify(intime, PASSWORD, latestCode(intime)).andExpect(status().isOk());
        clock.advance(Duration.ofSeconds(1));
        expectBadCode(verify(late, PASSWORD, latestCode(late)));
    }

    @Test
    void fiveWrongTriesUseUpTheCode() throws Exception {
        String email = signedUp();
        String code = latestCode(email);

        for (int i = 0; i < 5; i++) {
            expectBadCode(verify(email, PASSWORD, wrong(code)));
        }
        expectBadCode(verify(email, PASSWORD, code));

        assertEquals(5, verification(email).getFailedAttempts());
        assertNull(verification(email).getCodeHash());
        assertFalse(user(email).isEmailVerified());
    }

    @Test
    void aNewCodeReplacesTheOldOne() throws Exception {
        String email = signedUp();
        String first = latestCode(email);
        clock.advance(Duration.ofSeconds(60));
        String answer = sendCode(email, PASSWORD).andExpect(status().isNoContent())
                .andReturn().getResponse().getContentAsString();
        assertTrue(answer.isEmpty());

        expectBadCode(verify(email, PASSWORD, first));
        verify(email, PASSWORD, latestCode(email)).andExpect(status().isOk());
    }

    // ---------- limits ----------

    @Test
    void oneCodeAMinuteAndFiveADay() throws Exception {
        String email = signedUp();

        clock.advance(Duration.ofSeconds(59));
        expectTooMany(sendCode(email, PASSWORD), TOO_SOON);
        clock.advance(Duration.ofSeconds(1));
        for (int i = 0; i < 4; i++) { // with the sign-up's code: 5
            sendCode(email, PASSWORD).andExpect(status().isNoContent());
            clock.advance(Duration.ofMinutes(1));
        }
        expectTooMany(sendCode(email, PASSWORD), TOO_MANY);
        expectTooMany(register(email, PASSWORD), TOO_MANY);
        assertEquals(5, mail.sentTo(email).size());

        clock.advance(Duration.ofHours(24));
        sendCode(email, PASSWORD).andExpect(status().isNoContent());
        assertEquals(1, verification(email).getSentCount());
    }

    // ---------- sign up again ----------

    @Test
    void signingUpAgainBeforeVerifyingReplacesNameAndPassword() throws Exception {
        String email = signedUp();
        UUID id = user(email).getId();

        // Too soon: refused as a whole, the first name and password stay.
        expectTooMany(register(email, "Other-pass-1", "Bea"), TOO_SOON);
        assertEquals("Ann", user(email).getUsername());
        login(email, PASSWORD).andExpect(error(HttpStatus.FORBIDDEN));

        clock.advance(Duration.ofSeconds(60));
        register(email, "Other-pass-1", "Bea").andExpect(status().isCreated());

        assertEquals(id, user(email).getId());
        assertEquals("Bea", user(email).getUsername());
        assertEquals(2, mail.sentTo(email).size());
        login(email, PASSWORD).andExpect(error(HttpStatus.UNAUTHORIZED));
        verify(email, "Other-pass-1", latestCode(email)).andExpect(status().isOk());
        register(email, PASSWORD).andExpect(error(HttpStatus.CONFLICT));
    }

    // ---------- refusals ----------

    @Test
    void theCodeIsUselessWithoutThePassword() throws Exception {
        String email = signedUp();

        for (ResultActions refused : new ResultActions[] {
                verify(email, "stranger-pass", latestCode(email)),
                verify(email, null, latestCode(email)),
                verify(uniqueEmail(), PASSWORD, latestCode(email)),
                sendCode(email, "stranger-pass"),
                sendCode(email, null),
                sendCode(uniqueEmail(), PASSWORD)}) {
            JsonNode body = read(refused.andExpect(error(HttpStatus.UNAUTHORIZED)));
            assertEquals("Invalid email or password.", body.get("message").asText());
        }

        assertEquals(0, verification(email).getFailedAttempts());
        assertFalse(user(email).isEmailVerified());
        assertEquals(1, mail.sentTo(email).size());
    }

    @Test
    void aMalformedEmailCreatesNoAccount() throws Exception {
        long before = users.count();

        for (String email : new String[] {null, "", "ann", "ann@", "@example.test", "an n@example.test",
                "Ann <ann@example.test>", " ann@example.test", "a".repeat(250) + "@example.test"}) {
            JsonNode body = read(register(email, PASSWORD).andExpect(error(HttpStatus.BAD_REQUEST)));
            assertEquals(BAD_EMAIL, body.get("message").asText(), email);
        }

        assertEquals(before, users.count());
    }

    @Test
    void aMissingOrShortPasswordCreatesAndReplacesNothing() throws Exception {
        String unverified = signedUp();
        clock.advance(Duration.ofSeconds(60)); // a new code is allowed again, so only the password refuses
        long before = users.count();

        for (String password : new String[] {null, "", "        ", "Short-1"}) {
            for (String email : new String[] {uniqueEmail(), unverified}) {
                JsonNode body = read(register(email, password, "Bea").andExpect(error(HttpStatus.BAD_REQUEST)));
                assertEquals(SHORT_PASSWORD, body.get("message").asText(), password);
            }
        }

        assertEquals(before, users.count());
        assertEquals("Ann", user(unverified).getUsername());
        assertEquals(1, mail.sentTo(unverified).size());
        verify(unverified, PASSWORD, latestCode(unverified)).andExpect(status().isOk());
        register(uniqueEmail(), "8chars-1").andExpect(status().isCreated());
    }

    @Test
    void aPasswordTooLongToHashIsRefusedNotAServerError() throws Exception {
        String email = uniqueEmail();
        // BCrypt takes 72 bytes; 37 two-byte characters are 74.
        for (String password : new String[] {"a".repeat(73), "é".repeat(37)}) {
            JsonNode body = read(register(email, password).andExpect(error(HttpStatus.BAD_REQUEST)));
            assertEquals("Password is too long.", body.get("message").asText());
        }
        register(email, "a".repeat(72)).andExpect(status().isCreated());
    }

    @Test
    void aMailFailureKeepsTheAccountAndANewCodeCanBeSent() throws Exception {
        String email = uniqueEmail();
        mail.fail();
        register(email, PASSWORD).andExpect(status().isCreated());
        assertTrue(mail.sentTo(email).isEmpty());

        mail.recover();
        clock.advance(Duration.ofSeconds(60));
        sendCode(email, PASSWORD).andExpect(status().isNoContent());
        verify(email, PASSWORD, latestCode(email)).andExpect(status().isOk());
    }

    // ---------- helpers ----------

    private void expectBadCode(ResultActions result) throws Exception {
        JsonNode body = read(result.andExpect(error(HttpStatus.BAD_REQUEST)));
        assertEquals(BAD_CODE, body.get("message").asText());
    }

    private void expectTooMany(ResultActions result, String message) throws Exception {
        JsonNode body = read(result.andExpect(error(HttpStatus.TOO_MANY_REQUESTS)));
        assertEquals(message, body.get("message").asText());
    }

    private static String wrong(String code) {
        return "%06d".formatted((Integer.parseInt(code) + 1) % 1_000_000);
    }

    private static String uniqueEmail() {
        return "verify-" + UUID.randomUUID().toString().substring(0, 8) + "@example.test";
    }

    private String signedUp() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD).andExpect(status().isCreated());
        return email;
    }

    private User user(String email) {
        return users.findByEmail(email).orElseThrow();
    }

    private EmailVerification verification(String email) {
        return verifications.findById(user(email).getId()).orElseThrow();
    }

    private ResultActions register(String email, String password) throws Exception {
        return register(email, password, "Ann");
    }

    private ResultActions register(String email, String password, String username) throws Exception {
        return send("register", "email", email, "username", username, "password", password);
    }

    private ResultActions login(String email, String password) throws Exception {
        return send("login", "email", email, "password", password);
    }

    private ResultActions verify(String email, String password, String code) throws Exception {
        return send("verify-email", "email", email, "password", password, "code", code);
    }

    private ResultActions sendCode(String email, String password) throws Exception {
        return send("verification-code", "email", email, "password", password);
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
