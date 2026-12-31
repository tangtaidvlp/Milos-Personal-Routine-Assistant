package com.tom.payment.routinemanager.integration;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import com.tom.payment.routinemanager.support.BaseComponentTest;
import com.tom.payment.routinemanager.support.TestUser;

import io.jsonwebtoken.Jwts;

/**
 * Connection: Spring Security with the JWT filter. A protected endpoint accepts only
 * a valid token issued by this backend.
 */
class JwtSecurityIntegrationTest extends BaseComponentTest {

    private String settingsUrl(TestUser user) {
        return "/api/v1/users/" + user.id() + "/settings";
    }

    @Test
    void validTokenIsAccepted() throws Exception {
        TestUser user = newUser("jwt");
        mvc.perform(as(user, get(settingsUrl(user)))).andExpect(status().isOk());
    }

    @Test
    void missingTokenIsNotAuthenticated() throws Exception {
        TestUser user = newUser("jwt");
        mvc.perform(get(settingsUrl(user))).andExpect(error(HttpStatus.UNAUTHORIZED));
    }

    @Test
    void nonBearerSchemeIsNotAuthenticated() throws Exception {
        TestUser user = newUser("jwt");
        mvc.perform(get(settingsUrl(user)).header(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz"))
                .andExpect(error(HttpStatus.UNAUTHORIZED));
    }

    @Test
    void garbageTokenIsNotAuthenticated() throws Exception {
        TestUser user = newUser("jwt");
        mvc.perform(get(settingsUrl(user)).header(HttpHeaders.AUTHORIZATION, "Bearer garbage"))
                .andExpect(error(HttpStatus.UNAUTHORIZED));
    }

    @Test
    void tamperedTokenIsNotAuthenticated() throws Exception {
        TestUser user = newUser("jwt");
        String token = user.accessToken();
        // First signature character: all 6 bits are data (the last character has unused low bits).
        int i = token.lastIndexOf('.') + 1;
        String tampered = token.substring(0, i) + (token.charAt(i) == 'A' ? 'B' : 'A') + token.substring(i + 1);
        mvc.perform(get(settingsUrl(user)).header(HttpHeaders.AUTHORIZATION, "Bearer " + tampered))
                .andExpect(error(HttpStatus.UNAUTHORIZED));
    }

    @Test
    void tokenSignedWithAnotherKeyIsNotAuthenticated() throws Exception {
        TestUser user = newUser("jwt");
        String forged = Jwts.builder()
                .subject(user.id().toString())
                .claim("email", user.email())
                .signWith(Jwts.SIG.HS256.key().build())
                .compact();
        mvc.perform(get(settingsUrl(user)).header(HttpHeaders.AUTHORIZATION, "Bearer " + forged))
                .andExpect(error(HttpStatus.UNAUTHORIZED));
    }

    /** Else a copied refresh cookie would keep working as a bearer token after sign-out (B021). */
    @Test
    void refreshTokenIsNotAnAccessToken() throws Exception {
        TestUser user = newUser("jwt");
        // Token expiry is checked against the real time, so the test clock's date would be an expired token.
        clock.advance(Duration.between(clock.instant(), Instant.now()));
        String refreshToken = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", user.email(), "password", PASSWORD))))
                .andReturn().getResponse().getCookie("refresh_session").getValue();
        for (String url : List.of(settingsUrl(user), "/api/v1/app-config")) {
            mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, "Bearer " + refreshToken))
                    .andExpect(error(HttpStatus.UNAUTHORIZED));
        }
    }

    @Test
    void prometheusAndInfoAreOpenButOtherActuatorEndpointsAreNot() throws Exception {
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isOk())
                .andExpect(content().string(containsString("jvm_memory_used_bytes")));
        mvc.perform(get("/actuator/info")).andExpect(status().isOk())
                .andExpect(content().string(containsString("\"commit\"")));
        mvc.perform(get("/actuator/env")).andExpect(error(HttpStatus.UNAUTHORIZED));
    }
}
