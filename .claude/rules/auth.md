---
paths:
  - "**/routinemanager/service/AuthenticationService.java"
  - "**/routinemanager/service/EmailVerificationService.java"
  - "**/routinemanager/service/AddressRateLimiter.java"
  - "**/routinemanager/service/SlidingWindow.java"
  - "**/routinemanager/config/AuthRateLimitProperties.java"
  - "**/routinemanager/*/AddressRateLimit*Test.java"
  - "**/Caddyfile"
  - "**/routinemanager/config/JwtSigningKey.java"
  - "**/routinemanager/service/AccountMail*.java"
  - "**/routinemanager/service/EmailedCodeRules.java"
  - "**/routinemanager/model/EmailedCode.java"
  - "**/routinemanager/*/PasswordReset*.java"
  - "**/routinemanager/config/ResendMailSender.java"
  - "**/routinemanager/*/ResendMailSenderTest.java"
  - "**/routinemanager/model/EmailVerification.java"
  - "**/routinemanager/*/EmailVerification*Test.java"
  - "**/routinemanager/api/AuthenticationController.java"
  - "**/routinemanager/config/SecurityConfig.java"
  - "**/routinemanager/config/JwtAuthenticationFilter.java"
  - "**/routinemanager/model/RefreshToken.java"
  - "**/routinemanager/repository/RefreshTokenRepository.java"
  - "**/routinemanager/*/SignIn*Test.java"
  - "**/routinemanager/*/Jwt*Test.java"
---

# Auth and JWT

Spec (sign-in refusals): `../specs/.done.F008-technical-enhancement-update-backend-testing-structure/`.

- `/api/v1/auth/*` (`AuthenticationController`): login, register, verify-email, verification-code, password-reset, password-reset/code, password-reset/password, refresh, logout.
- `POST /api/v1/auth/login`: access token in the JSON body; refresh token as an httpOnly cookie, path-scoped to `/api/v1/auth` so that refresh and logout both receive it.
- `login`, `verify-email` and `verification-code` check email + password in one method (`authenticate`) that locks the user row: 401 for both wrong email and wrong password, then anything else.
- `POST /api/v1/auth/refresh`: reads the refresh token from the cookie, returns a new access token.
- `POST /api/v1/auth/logout`: deletes the cookie's stored token (that session only; the user's others stay), clears the cookie, always 200 (also with no cookie or an unknown or expired token). No access token needed.
- `ExpiredSessionCleanupJob` deletes expired refresh tokens daily, on the `app.activity.retention-cron` schedule.
- Signing key: `config/JwtSigningKey` from `JWT_SECRET` (`app.jwt.secret`, at least 32 bytes in UTF-8), so tokens survive a restart. `prod` does not start without it; other profiles make a random key when it is empty; a short value stops every profile. Never print the value.
- `RefreshToken`: persisted, with expiry and revocation. Expiry is checked with the injected `Clock`.
- `JwtAuthenticationFilter` runs in every profile except `local`/`fast` (they permit all). A malformed or forged bearer token leaves the request unauthenticated (401), never a 500. A refresh token (no `email` claim) is not accepted as a bearer token. No valid token → 401 `ApiError` with message `Please sign in to continue.`
- Refusals (F008): wrong email or password → 401 `Invalid email or password.` (same body for both); registration with a verified email → 409; unknown/revoked/expired refresh token → 401.

## Limits per client address (B021)

- `AddressRateLimiter` (in memory, `SlidingWindow`, `Clock`-based): `login`, `verify-email` and `verification-code` together 10 per 15 minutes; `register` 5 per 24 hours; the three `password-reset` calls together 10 per 15 minutes, counted apart (same setting as the password checks). Over → 429, nothing recorded. Config `app.auth.rate-limit.*`; `fast` and `local` raise both to 1000 (browser tests).
- Password checks and reset calls count every attempt, in the controller, before any database work. Sign-ups count only after the email and password format checks, before the email is looked up.
- Address = `request.getRemoteAddr()`. In `prod` `forward-headers-strategy: framework` takes it from the proxy's headers: Caddy replaces a client's `X-Forwarded-For`, and both Caddyfiles strip `Forwarded` (Spring reads it first). Keep that, and publish no app port.
- Tests: `TestSupportConfig` gives each MockMvc request its own address; a limit test sets one itself.

## Email verification (F043, spec `../specs/.done.F043-email-verification/`)

- `users.email_verified`: no sign-in until true. `login` with the right password on an unverified account → 403 `Please verify your email to sign in.`
- `POST /register`: malformed email → 400; password null, blank or under 8 characters → 400 `Password must be at least 8 characters.` (new passwords only: older accounts still sign in); over 72 bytes (BCrypt's limit) → 400 `Password is too long.` An unverified email signed up again gets the new name and password and a new code (a 429 rolls the replacement back).
- `POST /verify-email` (`email, password, code`): same answer and cookie as login; wrong, expired, used or used-up code → 400. A verified account just signs in.
- `POST /verification-code` (`email, password`): 204, also when already verified (nothing sent).
- `EmailedCodeRules` (shared with the password reset): 6 digits, BCrypt-hashed, 5 wrong tries, one send per 60 s and 10 per 24-hour window. A verification code works for 15 minutes; over a send limit → 429. Callers hold the user row lock. `verifyEmail` and `useCode` have `noRollbackFor` so wrong tries are counted.
- `AccountMailer` sends every account email (`AccountMailEvent`) after commit, `@Async`; a failure is logged with the user id and exception class only. Never log the code, the address or a request record (it holds the password).
- Sending: `MailSender`, `app.mail.from`. Local: SMTP (`spring.mail.*`) to Mailpit (`docker compose up -d mailpit`, inbox http://localhost:8025). `prod`: `config/ResendMailSender` posts to Resend's HTTPS API (Railway blocks SMTP); the start stops without `RESEND_API_KEY` and `MAIL_FROM`.

## Password reset (F047, spec `../specs/F047-forgot-password/`)

- `POST /password-reset` (`email`): always 204. For an unknown email or over a send limit nothing is sent; never answer differently, it would show who has an account.
- `POST /password-reset/code` (`email, code`): 200 `{resetKey}` (random, BCrypt-hashed, 5 minutes, one use); wrong, expired, used or used-up code and unknown email → 400 with one message. The code works for 5 minutes. `noRollbackFor` keeps the wrong tries.
- `POST /password-reset/password` (`email, resetKey, newPassword`): 204, no session. Password rules first (400, the key survives), then the key (400 `This password reset has expired. Please start again.`). Sets `email_verified`, deletes all the user's refresh tokens, emails "Your Milos password was changed". Access tokens already out live up to 15 minutes more.
- `password_reset`: one row per user, kept after use for the send limits.
