---
paths:
  - "**/routinemanager/service/AuthenticationService.java"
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

- `/api/v1/auth/*` (`AuthenticationController`): login, register, refresh, logout.
- `POST /api/v1/auth/login`: access token in the JSON body; refresh token as an httpOnly cookie, path-scoped to `/api/v1/auth/refresh`.
- `POST /api/v1/auth/refresh`: reads the refresh token from the cookie, returns a new access token.
- `RefreshToken`: persisted, with expiry and revocation. Expiry is checked with the injected `Clock`.
- `JwtAuthenticationFilter` runs in every profile except `local`/`fast` (they permit all). A malformed or forged bearer token leaves the request unauthenticated (401), never a 500. No valid token → 401 `ApiError` with message `Please sign in to continue.`
- Refusals (F008): wrong email or password → 401 `Invalid email or password.` (same body for both); duplicate registration → 409; unknown/revoked/expired refresh token → 401.
- **Known gap — don't copy this pattern; don't fix it unless asked:** the signing key is generated in memory at startup (`AuthenticationService`: `Jwts.SIG.HS256.key().build()`), so every restart invalidates all tokens. It breaks the "JWT key from a secret" rule in `CLAUDE.md`.
