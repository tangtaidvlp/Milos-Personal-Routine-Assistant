package com.tom.payment.routinemanager.api;

import io.swagger.v3.oas.annotations.Operation;
import com.tom.payment.routinemanager.dto.*;
import com.tom.payment.routinemanager.service.AddressRateLimiter;
import com.tom.payment.routinemanager.service.AuthenticationService;
import com.tom.payment.routinemanager.service.PasswordResetService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthenticationController {

    private final AuthenticationService authenticationService;
    private final PasswordResetService passwordResetService;
    // Password checks are counted here, before the service opens a transaction. The address is the
    // client's: prod applies the proxy's forwarded headers (B021).
    private final AddressRateLimiter addressRateLimiter;
    private static final String REFRESH_TOKEN_COOKIE = "refresh_token";
    private static final int REFRESH_TOKEN_MAX_AGE = 604800; // 7 days in seconds

    public AuthenticationController(AuthenticationService authenticationService,
                                    PasswordResetService passwordResetService,
                                    AddressRateLimiter addressRateLimiter) {
        this.authenticationService = authenticationService;
        this.passwordResetService = passwordResetService;
        this.addressRateLimiter = addressRateLimiter;
    }

    @Operation(summary = "Register account")
    @PostMapping("/register")
    public ResponseEntity<RegisterResponse> register(@RequestBody RegisterRequest request, HttpServletRequest httpRequest) {
        RegisterResponse response = authenticationService.register(request, httpRequest.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Operation(summary = "Log in")
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(
            @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse response) {

        addressRateLimiter.checkPassword(httpRequest.getRemoteAddr());
        return signedIn(authenticationService.login(request), response);
    }

    @Operation(summary = "Verify the email with its code and log in")
    @PostMapping("/verify-email")
    public ResponseEntity<LoginResponse> verifyEmail(
            @RequestBody VerifyEmailRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse response) {

        addressRateLimiter.checkPassword(httpRequest.getRemoteAddr());
        return signedIn(authenticationService.verifyEmail(request), response);
    }

    @Operation(summary = "Email a new verification code")
    @PostMapping("/verification-code")
    public ResponseEntity<Void> sendVerificationCode(@RequestBody SendCodeRequest request, HttpServletRequest httpRequest) {
        addressRateLimiter.checkPassword(httpRequest.getRemoteAddr());
        authenticationService.sendVerificationCode(request);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Email a password reset code; the answer never tells whether the account exists")
    @PostMapping("/password-reset")
    public ResponseEntity<Void> requestPasswordReset(@RequestBody PasswordResetRequest request, HttpServletRequest httpRequest) {
        addressRateLimiter.resetPassword(httpRequest.getRemoteAddr());
        passwordResetService.sendCode(request.email());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Swap the password reset code for a key")
    @PostMapping("/password-reset/code")
    public ResponseEntity<PasswordResetKeyResponse> checkPasswordResetCode(
            @RequestBody PasswordResetCodeRequest request, HttpServletRequest httpRequest) {

        addressRateLimiter.resetPassword(httpRequest.getRemoteAddr());
        return ResponseEntity.ok(passwordResetService.checkCode(request));
    }

    @Operation(summary = "Set a new password with the reset key; ends every session")
    @PostMapping("/password-reset/password")
    public ResponseEntity<Void> changeForgottenPassword(
            @RequestBody ChangeForgottenPasswordRequest request, HttpServletRequest httpRequest) {

        addressRateLimiter.resetPassword(httpRequest.getRemoteAddr());
        passwordResetService.changePassword(request);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Refresh access token")
    @PostMapping("/refresh")
    public ResponseEntity<RefreshResponse> refresh(HttpServletRequest request) {
        // Extract refresh token from cookie
        String refreshToken = Arrays.stream(request.getCookies() != null ? request.getCookies() : new Cookie[0])
                .filter(cookie -> REFRESH_TOKEN_COOKIE.equals(cookie.getName()))
                .map(Cookie::getValue)
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Refresh token not found"));

        RefreshResponse refreshResponse = authenticationService.refresh(refreshToken);
        return ResponseEntity.ok(refreshResponse);
    }

    @Operation(summary = "Log out")
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = REFRESH_TOKEN_COOKIE, required = false) String refreshToken,
            HttpServletResponse response) {

        if (refreshToken != null) {
            authenticationService.logout(refreshToken);
        }
        // Max-age 0 clears it. The cookie jar is keyed by (domain, path, name),
        // so this must be built identically to the one set at login or the
        // delete silently targets nothing and the real cookie survives.
        response.addCookie(refreshTokenCookie("", 0));

        return ResponseEntity.ok().build();
    }

    private ResponseEntity<LoginResponse> signedIn(AuthTokens authTokens, HttpServletResponse response) {
        response.addCookie(refreshTokenCookie(authTokens.getRefreshToken(), REFRESH_TOKEN_MAX_AGE));
        return ResponseEntity.ok(authTokens.getLoginResponse());
    }

    /**
     * SameSite=Strict is correct here: the SPA is served from app.<domain> and
     * the API from api.<domain>, so API calls are same-site and the cookie is
     * first-party. Strict also keeps refresh and logout closed to CSRF, which
     * matters while csrf() is disabled. The path covers both of them and nothing
     * outside auth.
     */
    private Cookie refreshTokenCookie(String value, int maxAge) {
        Cookie cookie = new Cookie(REFRESH_TOKEN_COOKIE, value);
        cookie.setHttpOnly(true);
        cookie.setSecure(true);
        cookie.setPath("/api/v1/auth");
        cookie.setMaxAge(maxAge);
        cookie.setAttribute("SameSite", "Strict");
        return cookie;
    }

}
