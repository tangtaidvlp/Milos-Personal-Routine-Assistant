package com.tom.payment.routinemanager.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.dto.AuthTokens;
import com.tom.payment.routinemanager.dto.LoginRequest;
import com.tom.payment.routinemanager.dto.LoginResponse;
import com.tom.payment.routinemanager.dto.RefreshResponse;
import com.tom.payment.routinemanager.dto.RegisterRequest;
import com.tom.payment.routinemanager.dto.RegisterResponse;
import com.tom.payment.routinemanager.model.RefreshToken;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.RefreshTokenRepository;
import com.tom.payment.routinemanager.repository.UserRepository;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AuthenticationService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final UserService userService;
    private final Clock clock;
    // TODO: Externalise this configuration to application.properties or environment variables
    //  for better security and flexibility.
    private final SecretKey jwtSecretKey = Jwts.SIG.HS256.key().build(); 
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    // Sign-in refusals are client errors with a short message (FR-018,
    // specs/F008-…/contracts/sign-in-errors.md). Login uses one message for an unknown
    // email and a wrong password so it never reveals whether an account exists.
    static final String INVALID_LOGIN = "Invalid email or password.";
    static final String EMAIL_TAKEN = "An account with this email already exists.";
    static final String SESSION_EXPIRED = "Your session has expired. Please sign in again.";

    @Value("${jwt.access.expiration:900}") // 15 minutes in seconds
    private int accessTokenExpiration;

    @Value("${jwt.refresh.expiration:604800}") // 7 days in seconds
    private int refreshTokenExpiration;

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        // Check if user already exists
        if (userRepository.findByEmail(request.getEmail()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, EMAIL_TAKEN);
        }

        // Create new user
        User user = new User();
        user.setEmail(request.getEmail());
        user.setUsername(request.getUsername());
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        User savedUser;
        try {
            savedUser = userService.createUserAndDefaultRoutine(user);
        } catch (DataIntegrityViolationException e) {
            // Two sign-ups with one email passed the check above; the unique index (B018) refused the second.
            throw new ResponseStatusException(HttpStatus.CONFLICT, EMAIL_TAKEN);
        }

        return new RegisterResponse(
                savedUser.getId(),
                savedUser.getEmail(),
                savedUser.getUsername(),
                "User registered successfully."
        );
    }

    @Transactional
    public AuthTokens login(LoginRequest request) {
        // Find user by email
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, INVALID_LOGIN));

        // Verify password
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, INVALID_LOGIN);
        }

        // Generate access token
        String accessToken = generateAccessToken(user);

        // Generate and save refresh token
        Instant expiryDate = clock.instant().plusSeconds(refreshTokenExpiration);
        String refreshTokenValue = generateRefreshToken(user, expiryDate);
        saveRefreshToken(user.getId(), refreshTokenValue, expiryDate);

        LoginResponse loginResponse = new LoginResponse(
                accessToken,
                accessTokenExpiration,
            new LoginResponse.UserInfo(user.getId().toString(), user.getEmail(), user.getUsername(), user.isOnboardCompleted())
        );

        return new AuthTokens(loginResponse, refreshTokenValue);
    }

    public RefreshResponse refresh(String refreshTokenValue) {
        // Find refresh token
        RefreshToken refreshToken = refreshTokenRepository.findByTokenVal(refreshTokenValue)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, SESSION_EXPIRED));

        // Check if token is revoked
        if (refreshToken.getIsRevoked()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, SESSION_EXPIRED);
        }

        // Check if token is expired
        if (refreshToken.getExpiryDate().isBefore(clock.instant())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, SESSION_EXPIRED);
        }

        // Find user
        User user = userRepository.findById(refreshToken.getUserId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, SESSION_EXPIRED));

        // Generate new access token
        String accessToken = generateAccessToken(user);

        return new RefreshResponse(accessToken, accessTokenExpiration);
    }

    @Transactional
    public void logout(UUID userId) {
        // Revoke all refresh tokens for the user
        refreshTokenRepository.deleteByUserId(userId);
    }

    public String extractUserId(String token) {
        return parseClaims(token).getSubject();
    }

    public String extractUsername(String token) {
        Claims claims = parseClaims(token);
        String email = claims.get("email", String.class);
        if (email != null && !email.isBlank()) {
            return email;
        }
        return claims.getSubject();
    }

    public boolean isTokenValid(String token) {
        try {
            Claims claims = parseClaims(token);
            Date expiration = claims.getExpiration();
            return expiration != null && expiration.after(new Date());
        } catch (JwtException | IllegalArgumentException ex) {
            return false;
        }
    }

    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(jwtSecretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private String generateAccessToken(User user) {
        return Jwts.builder()
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .claim("name", user.getUsername())
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + accessTokenExpiration * 1000L))
                .signWith(jwtSecretKey)
                .compact();
    }

    private String generateRefreshToken(User user, Instant expiryDate) {
        return Jwts.builder()
                .subject(user.getId().toString())
                .issuedAt(new Date())
                .expiration(Date.from(expiryDate))
                .signWith(jwtSecretKey)
                .compact();
    }

    private void saveRefreshToken(UUID userId, String tokenValue, Instant expiryDate) {
        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setUserId(userId);
        refreshToken.setTokenVal(tokenValue);
        refreshToken.setExpiryDate(expiryDate);
        refreshToken.setIsRevoked(false);
        refreshTokenRepository.save(refreshToken);
    }

}
