package com.tom.payment.routinemanager.service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;

import javax.crypto.SecretKey;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;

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
import com.tom.payment.routinemanager.dto.SendCodeRequest;
import com.tom.payment.routinemanager.dto.VerifyEmailRequest;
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
    private final EmailVerificationService emailVerificationService;
    private final AddressRateLimiter addressRateLimiter;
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
    static final String EMAIL_NOT_VERIFIED = "Please verify your email to sign in.";
    static final String INVALID_EMAIL = "Please enter a valid email address.";
    static final String SHORT_PASSWORD = "Password must be at least 8 characters.";
    static final String LONG_PASSWORD = "Password is too long.";
    private static final int MAX_EMAIL_LENGTH = 254;
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_PASSWORD_BYTES = 72; // BCrypt throws beyond it

    @Value("${jwt.access.expiration:900}") // 15 minutes in seconds
    private int accessTokenExpiration;

    @Value("${jwt.refresh.expiration:604800}") // 7 days in seconds
    private int refreshTokenExpiration;

    /** A new account, or new name and password for one whose email is still unverified; emails a code. */
    @Transactional
    public RegisterResponse register(RegisterRequest request, String clientAddress) {
        requireValidEmail(request.getEmail());
        requireValidPassword(request.getPassword());
        // Counted only now so a typo doesn't use up the day, and before the email is looked up (B021).
        addressRateLimiter.signUp(clientAddress);
        User user = userRepository.findIdByEmail(request.getEmail())
                .flatMap(userRepository::findLockedById)
                .orElse(null);
        if (user != null && user.isEmailVerified()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, EMAIL_TAKEN);
        }

        boolean isNewAccount = user == null;
        if (isNewAccount) {
            user = new User();
            user.setEmail(request.getEmail());
        }
        user.setUsername(request.getUsername());
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        if (isNewAccount) {
            try {
                user = userService.createUserAndDefaultRoutine(user);
            } catch (DataIntegrityViolationException e) {
                // Two sign-ups with one email passed the check above; the unique index (B018) refused the second.
                throw new ResponseStatusException(HttpStatus.CONFLICT, EMAIL_TAKEN);
            }
        }
        // A 429 here rolls the whole sign-up back, including a replaced name and password.
        emailVerificationService.sendCode(user);

        return new RegisterResponse(
                user.getId(),
                user.getEmail(),
                user.getUsername(),
                "User registered successfully."
        );
    }

    @Transactional
    public AuthTokens login(LoginRequest request) {
        User user = authenticate(request.getEmail(), request.getPassword());
        if (!user.isEmailVerified()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, EMAIL_NOT_VERIFIED);
        }
        return signIn(user);
    }

    /** Verifies the email with its code and signs in; an already verified account just signs in. */
    @Transactional(noRollbackFor = ResponseStatusException.class) // keeps the count of wrong codes
    public AuthTokens verifyEmail(VerifyEmailRequest request) {
        User user = authenticate(request.email(), request.password());
        if (!user.isEmailVerified()) {
            emailVerificationService.useCode(user, request.code());
            user.setEmailVerified(true);
        }
        return signIn(user);
    }

    @Transactional
    public void sendVerificationCode(SendCodeRequest request) {
        User user = authenticate(request.email(), request.password());
        if (!user.isEmailVerified()) {
            emailVerificationService.sendCode(user);
        }
    }

    /** The user with these credentials, their row locked until the transaction ends. */
    private User authenticate(String email, String password) {
        User user = userRepository.findIdByEmail(email)
                .flatMap(userRepository::findLockedById)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, INVALID_LOGIN));
        if (password == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, INVALID_LOGIN);
        }
        return user;
    }

    private static void requireValidEmail(String email) {
        if (email != null && email.length() <= MAX_EMAIL_LENGTH) {
            try {
                InternetAddress address = new InternetAddress(email, true);
                address.validate(); // requires a domain
                // Refuses "Ann <ann@x.com>" and surrounding spaces, which parse to another address.
                if (address.getAddress().equals(email)) {
                    return;
                }
            } catch (AddressException e) {
                // refused below
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, INVALID_EMAIL);
    }

    /** At sign-up only: accounts made before the rule must still sign in (B021). */
    private static void requireValidPassword(String password) {
        if (password == null || password.isBlank() || password.length() < MIN_PASSWORD_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, SHORT_PASSWORD);
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, LONG_PASSWORD);
        }
    }

    private AuthTokens signIn(User user) {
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
    public void logout(String refreshTokenValue) {
        // This session only; the user's other devices stay signed in.
        refreshTokenRepository.deleteByTokenVal(refreshTokenValue);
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
                .id(UUID.randomUUID().toString()) // the other claims repeat within one second; the stored token must be unique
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
