package com.tom.payment.routinemanager.component;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tom.payment.routinemanager.support.BaseComponentTest;

/**
 * Flow: one client address can't guess passwords or create accounts without limit (B021):
 * 10 password checks per 15 minutes over the three endpoints, 10 password reset calls apart from
 * them (F047), 5 sign-ups per day.
 */
class AddressRateLimitComponentTest extends BaseComponentTest {

    private static final String TOO_MANY_ATTEMPTS = "Too many sign-in attempts. Please wait 15 minutes and try again.";
    private static final String TOO_MANY_SIGN_UPS = "Too many new accounts from your network. Please try again tomorrow.";

    @Test
    void theEleventhPasswordCheckOfOneAddressIsRefusedUntil15MinutesPass() throws Exception {
        String address = "203.0.113.1";
        for (int i = 0; i < 4; i++) {
            login(address).andExpect(error(HttpStatus.UNAUTHORIZED));
        }
        for (int i = 0; i < 3; i++) {
            verifyEmail(address).andExpect(error(HttpStatus.UNAUTHORIZED));
            sendCode(address).andExpect(error(HttpStatus.UNAUTHORIZED));
        }

        refused(login(address), TOO_MANY_ATTEMPTS);
        refused(verifyEmail(address), TOO_MANY_ATTEMPTS);
        refused(sendCode(address), TOO_MANY_ATTEMPTS);
        login("203.0.113.2").andExpect(error(HttpStatus.UNAUTHORIZED));

        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        login(address).andExpect(error(HttpStatus.UNAUTHORIZED));
    }

    @Test
    void theEleventhPasswordResetCallOfOneAddressIsRefusedAndCountsApartFromSignIns() throws Exception {
        String address = "203.0.113.5";
        Map<String, String> reset = Map.of("email", "nobody@example.test", "code", "000000",
                "resetKey", "no-key", "newPassword", PASSWORD);
        for (int i = 0; i < 4; i++) {
            from(address, "password-reset", reset).andExpect(status().isNoContent());
        }
        for (int i = 0; i < 3; i++) {
            from(address, "password-reset/code", reset).andExpect(error(HttpStatus.BAD_REQUEST));
            from(address, "password-reset/password", reset).andExpect(error(HttpStatus.BAD_REQUEST));
        }

        for (String endpoint : new String[] {"password-reset", "password-reset/code", "password-reset/password"}) {
            refused(from(address, endpoint, reset), "Too many attempts. Please wait 15 minutes and try again.");
        }
        login(address).andExpect(error(HttpStatus.UNAUTHORIZED));
    }

    @Test
    void theSixthSignUpOfOneAddressIsRefusedAndTyposDontCount() throws Exception {
        String address = "203.0.113.3";
        for (int i = 0; i < 6; i++) {
            register(address, "not-an-email", PASSWORD).andExpect(error(HttpStatus.BAD_REQUEST));
            register(address, newEmail(), "short").andExpect(error(HttpStatus.BAD_REQUEST));
        }
        for (int i = 0; i < 5; i++) {
            register(address, newEmail(), PASSWORD).andExpect(status().isCreated());
        }

        refused(register(address, newEmail(), PASSWORD), TOO_MANY_SIGN_UPS);
        register("203.0.113.4", newEmail(), PASSWORD).andExpect(status().isCreated());
    }

    private void refused(ResultActions result, String message) throws Exception {
        result.andExpect(error(HttpStatus.TOO_MANY_REQUESTS)).andExpect(jsonPath("$.message").value(message));
    }

    private static String newEmail() {
        return "address-" + UUID.randomUUID().toString().substring(0, 8) + "@example.test";
    }

    private ResultActions login(String address) throws Exception {
        return from(address, "login", Map.of("email", "nobody@example.test", "password", PASSWORD));
    }

    private ResultActions verifyEmail(String address) throws Exception {
        return from(address, "verify-email", Map.of("email", "nobody@example.test", "password", PASSWORD, "code", "000000"));
    }

    private ResultActions sendCode(String address) throws Exception {
        return from(address, "verification-code", Map.of("email", "nobody@example.test", "password", PASSWORD));
    }

    private ResultActions register(String address, String email, String password) throws Exception {
        return from(address, "register", Map.of("email", email, "username", "address-user", "password", password));
    }

    private ResultActions from(String address, String endpoint, Map<String, String> json) throws Exception {
        return mvc.perform(post("/api/v1/auth/" + endpoint)
                .with(request -> {
                    request.setRemoteAddr(address);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(json)));
    }
}
