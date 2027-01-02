# Environments & configuration

## Local services (docker-compose, P1)

Built: [`docker-compose.yml`](../../docker-compose.yml). `cp .env.example .env`, then `docker compose up -d` (postgres, redis, mailpit) or `scripts/dev/gen-jwt-keys.sh && docker compose --profile api up -d --build` (+ marunthagam-api on :8080). The postgres container creates `meno_owner` (Flyway) and `meno_app` (runtime) on first start. MinIO is not included yet: the `minio/minio` image is no longer published on Docker Hub, and nothing stores files yet.

| Service | Image (pin exact version in P1) | Port | Purpose |
|---|---|---|---|
| postgres | postgres:17 | 5432 | DB (`meno`, roles `meno_owner`, `meno_app`) |
| redis | redis:7 | 6379 | cache, rate limit, locks |
| minio | minio/minio | 9000/9001 | S3-compatible files |
| mailpit | axllent/mailpit | 8025 | catch-all email |
| marunthagam-api | built locally | 8080 | backend (profile `api`) |
| web | built locally / `pnpm dev` | 3000 | frontend |

## Configuration rules

- Backend: `application.yml` + `application-{local,test,staging,prod}.yml`; secrets only from environment variables (`MENO_DB_PASSWORD`, `MENO_JWT_PRIVATE_KEY`, …). Custom keys under `meno.<module>.*`.
- Web: build-time `NEXT_PUBLIC_*` only for non-secrets (API base path, Sentry DSN, flags). The web has **no secrets**.
- Desktop: API base URL + update channel baked per build; device credentials in OS keychain.
- Every variable is listed in `.env.example` (root) with a comment. Adding a variable = update `.env.example` + this file + GitHub Environment.
- On App Service (ADR-0018) the server-side values are **App settings** on each app, not a `.env` file. GitHub Environments `staging` / `production` hold only the deploy credentials (`AZURE_WEBAPP_NAME`, `AZURE_WEBAPP_PUBLISH_PROFILE`). See `AZURE_APP_SERVICE.md`.

## Variable catalogue (initial)

| Name | Used by | Secret | Notes |
|---|---|---|---|
| `MENO_DB_URL`, `MENO_DB_USER`, `MENO_DB_PASSWORD` | api | pw yes | runtime role `meno_app` |
| `MENO_FLYWAY_USER`, `MENO_FLYWAY_PASSWORD` | api | yes | owner role for migrations |
| `MENO_REDIS_URL` | api | no | |
| `MENO_FILES_S3_BUCKET`, `MENO_FILES_S3_ENDPOINT`, `MENO_FILES_S3_REGION`, `MENO_FILES_S3_ACCESS_KEY`, `MENO_FILES_S3_SECRET_KEY`, `MENO_FILES_S3_PATH_STYLE`, `MENO_FILES_S3_MAX_OBJECT_BYTES` | api | keys yes | Optional S3-compatible object storage for uploaded files (Cloudflare R2 / Backblaze B2 free tiers, any S3 store). Off while the bucket is blank: files stay in the database. Private bucket only; the API signs links of 5 minutes at most |
| `MENO_JWT_PRIVATE_KEY_PATH`, `MENO_JWT_PUBLIC_KEY_PATH` | api | private yes | ES256 PEM files (VM / Docker secrets) |
| `MENO_JWT_PRIVATE_KEY`, `MENO_JWT_PUBLIC_KEY` | api | private yes | PEM text instead of files (App Service app settings / Key Vault reference, ADR-0018); used only when the paths are unset |
| `MENO_JWT_KID`, `MENO_JWT_ISSUER` | api | no | rotated per runbook |
| `MENO_PAYMENT_VAULT_KEYRING`, `MENO_SECURITY_VAULT_KEYRING`, `MENO_COMPLIANCE_VAULT_KEYRING`, `MENO_AUDIT_KEYRING` (each with its `_KEY_ID`), `MENO_LICENSE_KEY_PEPPER` | api | yes | Encryption keys: bank accounts, PAN + webhook secrets, prescriptions, audit signatures, license keys. Empty = that data is refused with a 503. Create the missing ones with `infrastructure/azure/setup-encryption-keys.sh`; never replace one in use |
| `MENO_API_DOCS_ENABLED` | api | no | Swagger UI + `/v3/api-docs`; `false` in production |
| `MENO_MIN_PASSWORD_LENGTH` | api | no | Password minimum (10, SECURITY.md) |
| `MENO_MAIL_AUTH`, `MENO_MAIL_STARTTLS`, `MENO_MAIL_SSL` | api | no | SMTP login / STARTTLS (false for local Mailpit) / implicit TLS (true for port 465, e.g. Hostinger `smtp.hostinger.com`, with STARTTLS false). Host, port, user, password, from: `MENO_MAIL_*` above; no host = emails only logged |
| `MENO_EMAIL_VERIFICATION_TTL`, `MENO_VERIFICATION_RESEND_COOLDOWN` | api | no | Email link lifetime (24 h) and resend wait |
| `MENO_PASSWORD_RESET_TTL`, `MENO_PASSWORD_RESET_COOLDOWN`, `MENO_RATE_LIMIT_PASSWORD_FORGOT`, `MENO_RATE_LIMIT_PASSWORD_RESET` | api | no | Reset link lifetime (30 min, AUT-01), one email per user per cooldown, per-IP limits. Links use `MENO_PUBLIC_WEB_URL` + `/reset-password/?token=` |
| `MENO_RATE_LIMIT_ENABLED`, `MENO_RATE_LIMIT_LOGIN|REFRESH|SIGNUP|VERIFY|RESEND` | api | no | Per-IP limits in the API (SEC-10) |
| `MENO_RATE_LIMIT_IP`, `MENO_RATE_LIMIT_USER`, `MENO_RATE_LIMIT_TENANT`, `MENO_MAX_REQUEST_BYTES` | api | no | Ceilings per minute for all `/api` traffic per IP, user and tenant (0 = off); JSON body cap in bytes (413 above; 0 = off) |
| `MENO_FY_START_MONTH`, `MENO_GO_LIVE_MAX_DAYS_AHEAD` | api | no | Onboarding: FY start month (4 = April), latest go-live date (today + N) |
| `MENO_MEDICINE_PROVIDER`, `MENO_MEDICINE_BASE_URL`, `MENO_MEDICINE_API_KEY`, `MENO_MEDICINE_TIMEOUT`, `MENO_MEDICINE_PRODUCT_CACHE_TTL`, `MENO_MEDICINE_LOOKUPS_PER_MINUTE` | api | key yes | Medicine reference (INT-12 / CAT-24): `none` (default) or `drugdb`; keyless access is evaluation only, production needs the paid plan (R-46) |
| `MENO_GSTIN_PROVIDER`, `MENO_GSTIN_BASE_URL`, `MENO_GSTIN_API_KEY`, `MENO_GSTIN_TIMEOUT`, `MENO_GSTIN_CACHE_TTL`, `MENO_GSTIN_LOOKUPS_PER_MINUTE` | api | key yes | GSTIN fetch: `none` (default) or `gstverify` (candidate, R-31 ⚠) |
| `MENO_SIGNUP_ENABLED`, `MENO_SIGNUP_START_OPTIONS`, `MENO_SIGNUP_TERMS_VERSION` | api | no | Public sign-up switch (off in production until OTP + rate limits), "start with" options, version of the terms + privacy notice |
| `MENO_RATE_LIMIT_ENABLED`, `MENO_RATE_LIMIT_IP`, `MENO_RATE_LIMIT_USER`, `MENO_RATE_LIMIT_TENANT`, `MENO_MAX_REQUEST_BYTES` | api | no | Abuse limits per minute (SEC-10; 0 turns a ceiling off) and the JSON body cap in bytes. See `docs/runbooks/api-edge-protection.md` |
| `PORT` / `SERVER_PORT` | api | no | HTTP port (8080 locally, 80 on App Service) |
| `JAVA_OPTS` | api (App Service) | no | JVM flags (heap capped: the B1 plan is shared by four apps) |
| `MENO_MAIL_*` | api | yes | SMTP |
| `MENO_SENTRY_DSN` | api, web, desktop | no | |
| `MENO_GSP_*` | api | yes | e-invoice provider (P5) |
| `MENO_WHATSAPP_*`, `MENO_SMS_*` | api | yes | P5 |
| `MENO_PUSH_PROVIDER`, `MENO_PUSH_EXPO_ACCESS_TOKEN` | api | yes | Push to phones (MF-07). `none` until the Expo account has the Apple and Google keys |
| `APP_ENV`, `EXPO_PUBLIC_API_URL`, `EXPO_PUBLIC_EAS_PROJECT_ID`, `EXPO_OWNER`, `EXPO_PUBLIC_SENTRY_DSN`, `GOOGLE_SERVICES_FILE`, `SENTRY_ORG`, `SENTRY_PROJECT`, `SENTRY_AUTH_TOKEN` | mobile, kept at Expo (EAS) | only `SENTRY_AUTH_TOKEN` | See `docs/runbooks/mobile-release.md` |
| `EXPO_TOKEN` | GitHub Actions, Mobile build | yes | Starts a build at Expo |
| `NEXT_PUBLIC_API_BASE` | web | no | `/api/v1` |
