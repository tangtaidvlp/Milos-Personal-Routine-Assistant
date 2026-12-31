package com.tom.payment.routinemanager.config;

import java.nio.charset.StandardCharsets;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.util.StringUtils;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

/** The key that signs access tokens, from {@code JWT_SECRET}, so tokens survive a redeploy (B021). */
@Configuration(proxyBeanMethods = false)
public class JwtSigningKey {

    private static final int MIN_BYTES = 32; // HMAC-SHA256

    @Bean
    SecretKey jwtSecretKey(@Value("${app.jwt.secret:}") String secret, Environment environment) {
        return of(secret, environment.acceptsProfiles(Profiles.of("prod")));
    }

    /**
     * The key of this secret. Without one: a random key, or no start when {@code required}.
     * The messages must never contain the secret.
     */
    public static SecretKey of(String secret, boolean required) {
        if (!StringUtils.hasText(secret)) {
            if (required) {
                throw new IllegalStateException("JWT_SECRET must be set (at least " + MIN_BYTES + " bytes)");
            }
            return Jwts.SIG.HS256.key().build();
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_BYTES) {
            throw new IllegalStateException("JWT_SECRET must be at least " + MIN_BYTES + " bytes");
        }
        return Keys.hmacShaKeyFor(bytes);
    }
}
