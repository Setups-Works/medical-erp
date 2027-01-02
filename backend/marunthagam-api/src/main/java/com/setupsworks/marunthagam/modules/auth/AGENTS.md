# Module `auth` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P1 · **Features:** PLT-08, PLT-09, PLT-10

## Purpose
Login, token issue/refresh/rotation, logout, password reset, offline PIN setup, 2FA (P5).

## Owns tables
refresh_token, login_attempt, password_reset

## Public API (`auth.api`)
AuthFacade.currentUser()

## Events published
UserLoggedIn, UserLoggedOut

## Allowed dependencies
identity::api, tenancy::api, audit::api (records sign-in and sign out everywhere)

## Built so far (P1, from Kamesh's login work, 26-11-2026)
- `POST /api/v1/auth/login` `{identifier, password}`: identifier is the email or the Indian mobile (10 digits; `+91`, `91`, `0`, spaces and dashes allowed), decided 26-11-2026 (PLT-08; there is no username) → access token (ES256 JWT, 15 min) in body + `meno_refresh` HttpOnly, Secure, SameSite=Strict cookie (path `/api/v1/auth`)
- `POST /api/v1/auth/refresh` rotates the refresh token · `POST /api/v1/auth/logout` revokes the family · `POST /api/v1/auth/logout-all` (bearer) revokes every refresh token of the user, i.e. all browsers and counter PCs; access tokens already issued live out their 15 min · `GET /api/v1/auth/me`
- `GET /api/v1/auth/signup/options` and `POST /api/v1/auth/signup` (201, signed in like login; 200 on Idempotency-Key replay). Rules live in identity (`SignupFacade`); `SessionResponses` builds the body + cookie for login, refresh and sign-up.
- `POST /auth/verify-email` (public, token), `POST /auth/verify-email/resend`, `GET /auth/verification`, `POST /auth/verify-mobile/send` (bearer, 202 / 409 / 429 / 503 NOTIFICATION_CHANNEL_DISABLED) and `POST /auth/verify-mobile` `{code}` (bearer, 204 / 400 attemptsLeft / 409 / 423), both rate-limited. Login / refresh / logout / sign-up run with RLS bypass (`TenantContext.callAsSystem`) because no tenant is known yet.
- Rate limits (SEC-10, `security/RateLimitFilter`, `meno.rate-limit.*`): login 10/min, refresh 30/min, sign-up 5/10 min, verify 10/10 min, resend 5/h per client IP → 429 `COMMON_RATE_LIMITED` + Retry-After. In memory: move to Redis with a second instance. Also per-IP / per-user / per-tenant ceilings and a JSON body cap (`AuthenticatedRateLimitFilter`, `RequestSizeFilter`, 413 `COMMON_PAYLOAD_TOO_LARGE`): `docs/runbooks/api-edge-protection.md`.
- Forgot / reset password (AUT-01): `POST /auth/password/forgot` (always 202; email off the request thread after commit, so neither answer nor timing reveals an account; one email per user per cooldown) and `POST /auth/password/reset` (single-use link, 30 min, changes the password through `identity.api.PasswordAccounts`, clears lockout, revokes every refresh token of the user). Table `password_reset` (V202611262600, hash only, RLS). Contract = `contracts/openapi/proposed/auth.yaml`, now in the generated spec.
- **Phone app** (`AppSessionController`, MF-03): `POST /api/v1/auth/app/login` · `/refresh` · `/logout`, with the refresh token in the body, plus `refreshExpiresAt` and `idleMinutes`. Public like their web twins and counted by the same rate-limit rules (`/api/v1/auth/**/login`). A request with `Origin` or `Sec-Fetch-*` gets 403 `AUTH_APP_ONLY`. `ClientInfo.channel` (WEB by default) is stored on the token; refreshing through the other channel is `AUTH_REFRESH_INVALID`. Never add the refresh token to `TokenResponse`. Sign out everywhere is the existing `logout-all`. Tests: `AppSessionIntegrationTest`.
- The access token carries `sid`, the refresh token's family (MF-07), so a phone's push address ends with its sign-in: `logout` tells `notification.api.PushPhones`, and `LiveSessionsService` answers which sessions still stand.
- Table `refresh_token` (V202611261702, `channel` V202701021000). `login_attempt`, `AuthFacade`, events: not yet.
- Config `meno.auth.*` (refresh TTL, cookie secure); all from env, no hard-coded values.
- Documented in Swagger (`@Operation` + one `@ApiResponse` per error code); login/refresh/logout are marked public, `me` needs the bearer token.

## Error codes
AUTH_RESET_TOKEN_INVALID (410, expired or used reset link), AUTH_INVALID_CREDENTIALS (401), AUTH_LOCKED (423), AUTH_ACCOUNT_DISABLED (403), AUTH_REFRESH_INVALID (401), AUTH_REFRESH_REUSED (401), AUTH_2FA_REQUIRED (P5)

## Module rules
1. Refresh tokens stored hashed; reuse of a rotated token revokes the whole family.
2. Never reveal whether an email or mobile exists (same response for unknown user, malformed identifier and wrong password).
3. Rate limit login and reset endpoints.

Also follow `backend/marunthagam-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.

## Login history (ADM-05, `/admin/login-history`, Hub BE #1530 / FE #1531)
- No endpoint of its own: history is `GET /api/v1/audit-events?action=SIGN_IN|SIGN_OUT_ALL` (`audit.log.view`), sessions are `GET/DELETE /api/v1/auth/sessions`.
- Failed sign-ins are not in the audit log (no tenant is known for them); they raise a security signal only.

## Single sign-on (PLT-33, PLT-34; `/admin/sso`)
`SsoAdminService` (set-up), `SsoFlowService` with `OidcProtocol` / `SamlProtocol`, `ScimService`, `SsoPolicy` (enforce). People are created and switched off only through `identity::api` `DirectoryUsers`. Never accept an IdP-initiated SAML response, never hand-write signature checks, never log tokens or assertions. Settings: `meno.auth.sso.*`.

## Fast user switch at the counter (PLT-10, Hub #161)
- `GET /api/v1/auth/switch-users` and `POST /api/v1/auth/switch-user` `{userId, pin}`: bearer of a signed-in person of the business plus `X-Meno-Device` naming an ACTIVE registered device of it. Support sessions and API keys are refused.
- Success is an ordinary sign-in (access token, refresh cookie, login protection, `SIGN_IN` audit) and ends the session behind the cookie this computer held.
- Never answers 401 for a PIN (the client would renew and retry). Unknown person, another business, no PIN and wrong PIN all answer 400 `AUTH_PIN_INVALID`. Also `AUTH_PIN_LOCKED` (423), `AUTH_COUNTER_DEVICE_REQUIRED`, `AUTH_ACCOUNT_DISABLED`, `AUTH_PIN_NOT_ALLOWED`, `AUTH_SSO_REQUIRED` (403).
- Rate limit `switch-user` 15/min per IP.
- The device id is the registration the desktop app remembers, not a signature: the PIN, its lock and the signed-in session are what protect the switch.
- Not built: unlocking with a PIN while offline (OFFLINE_SYNC.md, P5 sync). Offline, the idle lock signs out as before.
