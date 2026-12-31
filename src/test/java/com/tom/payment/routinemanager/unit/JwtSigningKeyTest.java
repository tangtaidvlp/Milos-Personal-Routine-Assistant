package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.config.JwtSigningKey;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.SignatureException;

/** Rule: access tokens are signed with the configured secret; prod needs one of at least 32 bytes (B021). */
class JwtSigningKeyTest {

    private static final String SECRET = "0123456789-0123456789-0123456789";  // 32 bytes

    @Test
    void aTokenIsAcceptedAfterARestartWithTheSameSecretOnly() {
        String token = Jwts.builder().subject("ann").signWith(JwtSigningKey.of(SECRET, true)).compact();

        assertEquals("ann", subject(token, JwtSigningKey.of(SECRET, true)));
        SecretKey other = JwtSigningKey.of(SECRET.replace('0', 'x'), true);
        assertThrows(SignatureException.class, () -> subject(token, other));
    }

    @Test
    void aShortSecretIsRefusedInEveryProfileWithoutPrintingIt() {
        String shortSecret = SECRET.substring(1);
        for (boolean required : new boolean[] {true, false}) {
            Exception e = assertThrows(IllegalStateException.class, () -> JwtSigningKey.of(shortSecret, required));
            assertFalse(e.getMessage().contains(shortSecret));
        }
    }

    @Test
    void theLengthIsCountedInBytes() {
        JwtSigningKey.of("é".repeat(16), true);
    }

    @Test
    void noSecretStopsProdAndGivesARandomKeyElsewhere() {
        for (String none : new String[] {null, "", "   "}) {
            assertThrows(IllegalStateException.class, () -> JwtSigningKey.of(none, true));
        }
        assertNotEquals(JwtSigningKey.of("", false), JwtSigningKey.of("", false));
    }

    private static String subject(String token, SecretKey key) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload().getSubject();
    }
}
