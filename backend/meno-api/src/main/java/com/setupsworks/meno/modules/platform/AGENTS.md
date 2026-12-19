# Module `platform` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P2 · **Features:** PLT-22, PLT-39, PLT-44, SEC-07 · **ADR:** 0020, 0021

## Purpose
MENO staff realm (sign-in, platform permissions) and shared reference lists every tenant reads (PIN codes, IFSC).

## Owns tables
platform_user, platform_permission, platform_user_permission, reference_dataset, reference_dataset_load, ref_pincode, ref_ifsc (V202611272000); release_channel, rollout_stage, feature_flag, feature_flag_tenant, tenant_release_channel, desktop_release, platform_change (V202612061600); security_setting, security_severity, security_finding_source, asvs_chapter, security_finding, security_incident, security_certification, security_control, security_release_review, security_release_check, security_detection_rule, security_event, security_alert (V202612182300)

## Public API (`platform.api`)
`FeatureFlags.enabled(code)` / `.resolved()`: the flags as the current tenant sees them (other modules ask this, never read the flag tables). `PlatformChangeLog.record(action, subject, summary)` writes a staff change for another module's platform endpoints. `ReferenceLookup.pincode(pin)` / `.ifsc(code)` for address and bank forms in other modules. `pincode` reads `ref_pincode` first, then the online directory (`integrations::api.PincodeDirectory`, ADR-0021); answers kept in memory 24 h (max 5,000), outages not cached, never written to `ref_pincode`.

## Endpoints
- `POST /api/v1/platform/auth/login`, `GET /api/v1/platform/auth/me` (staff; token `realm=platform`, 1 h, no refresh)
- `GET /api/v1/platform/reference-data` (`platform.reference.view`; PINCODE carries `onlineLookup` = the online directory, or null when off), `GET …/{code}/loads` (last 20), `POST …/{code}/loads` multipart `file` + `sourceDate` + `replaceAnyway` (`platform.reference.manage`)
- `GET /api/v1/platform/dashboard` (totals) and `GET /api/v1/platform/customers?q&status&page&size` (businesses newest first, with active users, branches, set-up steps done of required, release channel) (PLT-15 / DSH-09; `platform.customer.view`, V202612131100, given to staff who may load reference data)
- `/api/v1/platform/releases/**` (PLT-39; `platform.release.view` reads, `platform.release.manage` writes): `options`; `flags` (GET, POST, PUT `/{code}` with If-Match), `flags/{code}/tenants` (GET) and `flags/{code}/tenants/{tenantId}` (PUT on / off, DELETE); `tenants?q` (find a business, with its channel) and `tenants/{id}/channel`; `desktop-releases` (GET, POST) with `/{id}/advance`, `/halt`, `/resume` (If-Match); `changes` (last 50)
- `/api/v1/platform/security/**` (PLT-44, SEC-07; `platform.security.view` reads, `.manage` writes): `options`, `overview`; `findings` (GET with status / source / severity / q, POST, PUT `/{id}` If-Match); `incidents` (GET, POST, PUT `/{id}` If-Match, POST `/{id}/certin-report` If-Match); `certifications` (GET, PUT `/{code}`); `controls` (GET, PUT `/{code}`); `settings/{code}` (PUT); `release-reviews` (GET, POST, GET `/{id}`, PUT `/{id}/checks/{chapter}`); `detection-rules` (GET, PUT `/{code}`); `alerts` (GET, POST `/{id}/handle`)
- `GET /api/v1/feature-flags` (any signed-in person): the business's channel and every flag on or off
- `GET /api/v1/reference/pincodes/{pin}`, `GET /api/v1/reference/ifsc/{ifsc}` (any tenant user)

## Rules
- Platform tokens work only under `/api/v1/platform/**`; tenant tokens never do (`security/PlatformRealm`). Permissions come from the token via `security/PlatformAccess`, never from tenant roles.
- A load replaces the whole list in one transaction; readers see the old list until commit. Every attempt (loaded or refused) is a `reference_dataset_load` row with file hash, counts and up to 50 sample problems.
- Refused: missing required columns, no usable rows, or fewer rows than `meno.platform.min-retained-ratio` (0.5) of today's list unless `replaceAnyway`.
- PIN file: India Post directory (one row per post office) grouped per PIN; state name must match the `state` table (letters only, "&" = "and", leading "The" ignored), else the row is skipped. Most common district wins; office names (minus S.O / B.O / H.O / G.P.O) become `localities`.
- Online PIN answers use the PIN-file rules (`PincodeFile.fromOffices`): unknown state → no answer, most common district, office names as localities.
- IFSC file: RBI or mirror CSV columns; IFSC `^[A-Z]{4}0[A-Z0-9]{6}$`, bank and branch required, first of a repeated IFSC wins.
- Sources, licences and cadence are data in `reference_dataset` (R-30 / R-21 / R-28 not signed off). HSN, ceiling prices and banned drugs are listed with `loadable = false`; their modules load them later.

- Flags (builder's rule, Prakalya to confirm): on for a business when it has its own setting, else when on for everyone, else when it is on the EARLY_ACCESS channel and the flag is on for early access. A business with no channel row is on STABLE.
- Desktop release: DRAFT (0 %) then each `rollout_stage` in order (5, 25, 100 are rows, not code); the last stage is COMPLETE. Only ROLLING_OUT can be HALTED (reason 3 to 200 characters); RESUME goes back to ROLLING_OUT at the same stage. A version is unique per channel.
- Every change by staff is a `platform_change` row (who, what, when); staff are not tenant users, so it is not a tenant audit.
- Business sizes come from the security-definer function `platform_customer_usage()` (counts only, empty outside the platform realm); staff still cannot read `app_user`, `branch` or `onboarding_progress` rows. "New" = signed up in the last 30 days and "set-up complete" = every required, available onboarding step done are the builder's rules, Prakalya to confirm.
- Suspend / resume (PLT-15): `POST /api/v1/platform/customers/{id}/suspend|resume` with `{reason}` (3 to 300 characters, `platform.customer.manage`). The status changes only through `platform_set_tenant_status()`; `security/TenantStatusFilter` (via `TenantStatusGate`, answers cached 5 s and forgotten on a change; `meno.security.tenant-status-cache`) refuses every call of a suspended business with 403 `TENANT_SUSPENDED`, and sign-in / refresh already refuse it. Data is never deleted. Errors: PLATFORM_CUSTOMER_REASON_INVALID (400), PLATFORM_CUSTOMER_ALREADY_SUSPENDED / PLATFORM_CUSTOMER_NOT_SUSPENDED (409). Every action is a `platform_change` row (TENANT_SUSPEND / TENANT_RESUME).
- The platform realm may read the `tenant` row (policy `platform_read`) so staff can pick a business by name or code; no other tenant table is open to staff.

- Security (PLT-44 / SEC-07, builder's rules and R-24 numbers awaiting `@prakalya`): finding deadline = found date + `security_severity.patch_days`; ACCEPTED_RISK needs a reason (10+ characters in the details); an incident marked CERT-In reportable gets `certin_due_at` = noticed time + `security_setting.certin_report_hours` (6); it can't be resolved until `certin_reported_at` is set; a report after the deadline is kept and shown as late; `security_event_keep_days` may never be below `log_retention_days` (180). A release review is cleared when no chapter is PENDING or FAIL.
- Signals: other modules and `security/` publish `security.SecuritySignal` (never with a secret, e-mail or number in `detail`); `SecuritySignalListener` stores it through `SecurityMonitoringService.record` (own transaction, system context, text passed through `LogRedactor`). A fault there is logged and never breaks a sign-in. `SecurityDetectionJob` runs `evaluate()` every 5 minutes: EVENT rules count `security_event`, AUDIT rules count `audit_log` through `security_audit_hits()` (counts only); one alert per rule and subject per window. No cluster lock: a second instance can only add an alert the first one's `alertSince` check already prevents.

## Error codes
PLATFORM_INVALID_CREDENTIALS (401), PLATFORM_ACCOUNT_DISABLED (403), PLATFORM_LOCKED (423), REFERENCE_DATASET_NOT_FOUND (404), REFERENCE_DATASET_NOT_LOADABLE (409), REFERENCE_LOAD_SHRINKS (409), REFERENCE_FILE_COLUMNS_MISSING / REFERENCE_FILE_NO_ROWS / REFERENCE_FILE_EMPTY / REFERENCE_FILE_UNREADABLE / REFERENCE_SOURCE_DATE_FUTURE (400), REFERENCE_PINCODE_NOT_FOUND / REFERENCE_IFSC_NOT_FOUND (404), PLATFORM_FLAG_CODE_INVALID / PLATFORM_CHANNEL_UNKNOWN / PLATFORM_RELEASE_VERSION_INVALID (400), PLATFORM_FLAG_NOT_FOUND / PLATFORM_TENANT_NOT_FOUND / PLATFORM_OVERRIDE_NOT_FOUND / PLATFORM_RELEASE_NOT_FOUND (404), PLATFORM_FLAG_EXISTS / PLATFORM_RELEASE_EXISTS / PLATFORM_RELEASE_NOT_ADVANCEABLE / PLATFORM_RELEASE_NOT_HALTABLE / PLATFORM_RELEASE_NOT_HALTED (409)

## Allowed dependencies
`integrations::api` (online PIN directory) · shared `security`, `common`

## Not built yet
Automatic halt of a desktop rollout on crash rate (needs crash reports from the desktop app, DSK-01), rollout by business rather than by percentage, flag rules by plan, Staff management screen, MFA (SEC-06), scheduled auto-download from data.gov.in / RBI, bank forms calling the IFSC lookup; party address forms (customers, suppliers, doctors) calling the PIN lookup when those screens ship.

## Built: scheduled reference refresh (PLT-22, Hub #777, 12-12-2026)
- `ReferenceRefreshService`, Sunday 03:00 IST: fetches `MENO_REFERENCE_PINCODE_URL` / `_IFSC_URL` (https, CSV, 100 MB), skips an unchanged file, loads through the same checks as an upload; `loaded_by` empty. Off until an address is set. ⚠ R-30 licence (GODL-India with attribution) not confirmed by a lawyer., SECURITY_SOURCE_UNKNOWN / SECURITY_SEVERITY_UNKNOWN / SECURITY_STATUS_INVALID / SECURITY_DATE_FUTURE / SECURITY_RISK_REASON_REQUIRED / SECURITY_REPORT_BEFORE_DETECTION / SECURITY_SETTING_RANGE / SECURITY_RETENTION_BELOW_REQUIRED / SECURITY_CHECK_NOTE_REQUIRED / SECURITY_RULE_RANGE (400), SECURITY_FINDING_NOT_FOUND / SECURITY_INCIDENT_NOT_FOUND / SECURITY_CERTIFICATION_NOT_FOUND / SECURITY_CONTROL_NOT_FOUND / SECURITY_SETTING_NOT_FOUND / SECURITY_REVIEW_NOT_FOUND / SECURITY_CHAPTER_NOT_FOUND / SECURITY_RULE_NOT_FOUND / SECURITY_ALERT_NOT_FOUND (404), SECURITY_INCIDENT_REPORT_FIRST / SECURITY_INCIDENT_NOT_REPORTABLE / SECURITY_INCIDENT_ALREADY_REPORTED / SECURITY_REVIEW_EXISTS / SECURITY_ALERT_CLOSED (409)
