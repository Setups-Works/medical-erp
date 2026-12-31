# API and edge protection (SEC-10)

Owner: Nitheesh (infra), Jeeva (API). Decision context: ADR-0018 (App Service now, VM later), `docs/security/SECURITY.md`.

## What protects the API, layer by layer

| Layer | Where | Status |
|---|---|---|
| Per-IP limits on public endpoints (login, refresh, sign-up, verify, password, invitations) | API `RateLimitFilter`, `meno.rate-limit.rules.*` | Built |
| Per-IP ceiling on all `/api/**` | API, `meno.rate-limit.ip` (`MENO_RATE_LIMIT_IP`, default 600 / min) | Built |
| Per-user ceiling | API `AuthenticatedRateLimitFilter`, `meno.rate-limit.user` (`MENO_RATE_LIMIT_USER`, 300 / min) | Built |
| Per-tenant ceiling | same filter, `meno.rate-limit.tenant` (`MENO_RATE_LIMIT_TENANT`, 1200 / min) | Built |
| JSON body size | API `RequestSizeFilter`, `MENO_MAX_REQUEST_BYTES` (1 MiB; 0 = off). Multipart: `MENO_MAX_UPLOAD_SIZE` | Built |
| Nginx zones, body and timeout limits, security headers, no public actuator / swagger | `infrastructure/nginx/` (VM setup only) | Written, `nginx -t` passes, not deployed |
| CORS | The API sends no CORS headers; web and API are same origin. Nothing to loosen | Built (by absence) |
| Abuse alerts (429 share and rate, 413 rate) | `infrastructure/monitoring/prometheus/alerts.yml`, group `meno-abuse` | Written, `promtool check rules` passes, not delivered anywhere (no Alertmanager receiver yet) |
| Azure WAF policy (Front Door) | `infrastructure/azure/waf.bicep` | Written, `bicep build` passes, **not applied** |
| CAPTCHA / bot check on sign-up and forgot password | needs a provider decision | **Not started**: see plan below |

Limits answer `429` Problem Details `COMMON_RATE_LIMITED` with `Retry-After`; oversized JSON answers `413` `COMMON_PAYLOAD_TOO_LARGE`. A capacity of 0 turns a scope off. User and tenant come from the verified token, never from a header. Counters are in memory (one API instance). Moving to two instances means moving them to Redis first (or the effective limit doubles).

## Tuning a limit (no code change)

1. Set the env var / App Service setting (names above; rules use `MENO_RATE_LIMIT_<RULE>`) and restart the app.
2. Watch logs for `Rate limit ... hit` / `User rate limit hit` / `Tenant rate limit hit` (no tokens or personal data are logged, only ids).
3. A legitimate customer blocked: raise `MENO_RATE_LIMIT_TENANT` or `_USER` first; do not turn the whole filter off (`MENO_RATE_LIMIT_ENABLED=false` is for emergencies only; write it down in the incident).

## Verify (anyone)

- API: `./mvnw verify` in `backend/marunthagam-api` (`EdgeProtectionIntegrationTest`, `AuthenticatedRateLimitFilterTest`, `RateLimitIntegrationTest`).
- Nginx: `infrastructure/nginx/test-config.sh` (Docker only; CI job "Nginx config").

## Nginx rollout (VM setup, later; a human does this)

1. Pin the image `nginx:1.27.3-alpine` in the VM compose override, mount `nginx.conf`, `conf.d/`, `snippets/` read-only and the TLS files at `/etc/nginx/tls/` (cert and key come from the VM, never git). Run non-root (the config listens on 8080 / 8443 and writes its pid to `/tmp`); add a healthcheck on `/healthz`.
2. If anything sits in front of nginx, fill `snippets/real-ip.conf` with its ranges first; otherwise every client shares one IP and per-IP limits fire for everyone.
3. `docker compose up -d nginx`, then `curl -I https://<host>/` and check the security headers, `curl https://<host>/actuator/prometheus` returns 404.
4. Keep nginx `client_max_body_size` in `/api/` equal to `MENO_MAX_UPLOAD_SIZE`.

**Rollback:** nginx: restore the previous config and `docker compose restart nginx` (or stop it; the API keeps its own limits). API limits: set the three ceilings to 0 and `MENO_MAX_REQUEST_BYTES=0` as app settings and restart; or redeploy the previous release (`docs/runbooks/rollback.md`). No database change is involved.

## Azure WAF / Front Door plan (infra PR, not applied)

Needed before the pilot goes public; costs money, so check the student budget first (Front Door Standard and WAF policy have a monthly base fee; the free alternative is to keep nginx + API limits on the VM and put Cloudflare free tier in front).

1. Bicep module `infrastructure/azure/waf.bicep` (written; parameters `policyName`, `sku`, `mode`, `rateLimitPerMinute`, `authRateLimitPerMinute`, `maxBodyBytes`, `authAllowedCountries`). Front Door Standard gets the custom rules only (rate limits, body size, optional geo); the Microsoft managed rules and bot manager need Premium, which the module adds when `sku` is Premium. It starts in Detection. Contents: WAF policy in Prevention mode (start in Detection for one week), managed rules (Microsoft DRS), a custom rate-limit rule per client IP, a geo / bot rule for `/api/v1/auth/*`, request body size check.
2. Attach to Front Door (or Application Gateway) in front of the App Service; restrict the App Service to Front Door's ID header / service tag so the WAF cannot be bypassed.
3. Bot check on public endpoints (sign-up, forgot password): a CAPTCHA provider needs a tech lead decision (privacy, cost) and a field in the sign-up request; not started (asked on Hub #942). The Premium bot manager rule set is not a CAPTCHA.
4. Abuse alerts: Prometheus rules `RateLimitHitsHigh`, `RateLimitShareHigh`, `OversizedRequestsHigh` are written (they use `http_server_requests_seconds_count` by status; thresholds are first guesses, tune after a week). Still open: an Alertmanager receiver, an Azure Monitor alert on WAF blocks, and a Grafana panel.

Check the file locally with `az bicep build --file infrastructure/azure/waf.bicep` (no Azure access needed). A human applies the Bicep with `what-if` first, then deploys to staging, then production.

## Redis counters (not done)
The API has no Redis client dependency yet (`MENO_REDIS_URL` is only an env placeholder), so counters stay in memory. Adding Redis is its own task (dependency, Testcontainers test, tech lead approval) and is needed before running two API instances.
