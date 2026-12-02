# Module `tenancy` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P1–P2 · **Features:** PLT-01…05, PLT-13

## Purpose
Tenant, company, branch, financial year, number series, tenant settings, edition guard.

## Owns tables
tenant, company, branch, financial_year, number_series, tenant_setting; platform lists `lookup_option`, `setting_definition`

## Public API (`tenancy.api`)
Built: `TenantFacade`, `BranchDirectory`, `OnboardingSteps`, `GoLiveCheck` SPI, `SettingsFacade` (`flag` / `number` / `option`), `LookupLists` (`options`, `contains`). `NumberSeriesFacade` (`next(branchId, docType, fyId, deviceId)`), `CompanyDirectory` (`registrations()`: the current tenant's companies with GSTIN, registration type + label, state code + name, PAN, primary; read-only, no permission check, used by the taxation GST configuration page). Planned: `BranchFacade`, `EditionGuard`. `TenantContext` lives in shared `security`.

## Events published
BranchCreated, FinancialYearClosed

## Allowed dependencies
audit::api (records set-up changes: business, company, licences, branches, books, settings, skips, go-live)

## Built so far (P1, 26-11-2026)
- `tenant` (V202611261700). `TenantFacade` (api): `isActive`, `createTenant`.
- `state` lookup (GST state codes, seeded, effective-dated) and sign-up columns on `tenant` (V202611262000). `TenantFacade`: `createTenant(NewTenant)`, `findBySignupKey`, `activeStates`, `isActiveState`.
- Tenant isolation (#7): `security/TenantContext` (+ `TenantContextFilter` from the token's `tid`), `TenantAwareDataSource` sets `app.tenant_id` / `app.rls_bypass` per connection, RLS policies on every tenant table (V202611262100), app connects as non-owner `meno_app`; `CrossTenantSupport` test helper + `RowLevelSecurityTest`. Not built: Hibernate filter (repositories name the tenant explicitly instead).
- Onboarding (V202611262300): `OnboardingService` + `/api/v1/onboarding/*` — checklist/resume, options, business, company & GST, licences, branches, books, configuration, skip, go-live readiness + go-live. `GoLiveCheck` SPI in `tenancy.api` (identity contributes OWNER_EMAIL_VERIFIED); `TenantWentLive` event. Permissions `tenancy.onboarding.view|manage`. Not yet: GSTIN fetch on the company step (call `/api/v1/gstin-verifications`), logo / scans (files), data / devices / plan / practice steps.
- Team step (27-11-2026): `onboarding_step` TEAM available (V202611271201); data lives in identity (invitations). `tenancy.api.BranchDirectory` (branch list for other modules) and `tenancy.api.OnboardingSteps.markDone` (implemented by `OnboardingService`; no-op once live) let identity mark the step without tenancy depending on it. `TenantFacade.displayName`.

- Configuration framework (Hub #460, 01-12-2026): `SettingsFacade` and `LookupLists` (api), both implemented by `TenantSettingsService`, which also owns typing and validation for the configuration step (one rule for save and read). Reads are always for the current tenant (`TenantContext`; no tenant parameter, so RLS can't silently turn another tenant's read into defaults); unknown key or wrong type → `IllegalArgumentException`; a stored value that no longer fits its definition → `IllegalStateException` instead of being used. No schema change.

## Built so far (P2, Number series, Hub BE #1070, 02-12-2026)
- `V202612020900__tenancy_number_series.sql`: `number_series` (see DATA_MODEL.md) with composite foreign keys to `branch` and
  `financial_year` (both gained `unique (id, tenant_id)`), RLS, version, audit columns, `issued_count` / `last_issued_at` (set by the
  allocator), CHECKs for the prefix shape, padding 1–9, `next_value` range and the 16-character limit, unique per scope and unique
  `(tenant_id, prefix, fy_id)`. Platform list `document_type` (`lookup_option`): INV Sales invoice, PUR Purchase invoice, SR Sales return,
  PR Purchase return, CN Credit note, DN Debit note, RCPT Receipt (the codes FEATURES.md PLT-05 names; the module that creates another
  document adds its row). **No series are seeded.** `device_id` is a plain nullable uuid: there is no device table yet.
- Permission `tenancy.numbering.manage` ("Set up document number series"): OWNER only. Reading needs it too (admin page, PAGES.md: OW).
- `GET /api/v1/number-series?branchId&docType&fyId&active&page&size` (page envelope; each item: id, branchId, branchName, docType,
  docTypeLabel, fyId, fyLabel "2026-27", deviceId, prefix, padding, nextValue, `preview` = next number as printed, active, `locked`,
  updatedAt, version), `GET /api/v1/number-series/options` (branches, financial years, document types, maxLength 16),
  `POST /api/v1/number-series` (`{ branchId, docType, fyId, prefix, padding, startValue? }`, 201 + ETag) and
  `PUT /api/v1/number-series/{id}` (`{ prefix, padding, nextValue, active }`, If-Match = version). `NumberSeriesService` (also the
  facade implementation) + `NumberSeriesStore` (JDBC) + `NumberSeriesController`. Audit entity NUMBER_SERIES, before / after = changed values.
- **Allocator** `tenancy.api.NumberSeriesFacade.next(branchId, docType, fyId, deviceId)` -> `IssuedNumber(seriesId, number, sequence)`
  for the current tenant. One `UPDATE number_series SET next_value = next_value + 1 … RETURNING` (row lock held to the end of the caller's
  transaction: no gaps, no duplicates; a rolled-back document gives its number back). `@Transactional(MANDATORY)`: calling it outside a
  transaction fails. 409 `TENANCY_NUMBER_SERIES_MISSING` / `_INACTIVE` / `_EXHAUSTED`. Issuing does not bump `version`.
- Rules (mine, Prakalya to confirm): number = `<prefix>/<FY yy-yy>/<zero-padded sequence>`; GST Rule 46 limit of 16 characters
  (prefix + 1 + 5 + 1 + padding) applied to every document type, not only invoices (400 TENANCY_NUMBER_SERIES_TOO_LONG, also a DB CHECK);
  prefix is letters, digits, hyphen, slash, 1–10, stored upper-case; one series per branch + type + FY (409 …_EXISTS); one prefix per tenant
  per FY across branches and types (409 …_PREFIX_TAKEN) so two documents never print the same number in a year; prefix and padding can
  change only until the first number is issued (409 …_LOCKED); the next value can be raised, never lowered (409 …_NEXT_LOWER); the sequence
  can never outgrow its digits (400 …_VALUE_TOO_LARGE; allocator 409 …_EXHAUSTED); branch, document type and FY are fixed after creation
  (PUT takes none of them); never deleted, only inactive, and an inactive series issues nothing; unchanged save = no version or audit entry;
  the FY in the number is the start and end year of its dates; closed financial years are not blocked.
- Not built: device registry and device blocks for offline sync, creating default series at branch / FY creation, any consumer of the
  allocator (no documents exist yet), a per-document-type default prefix.

## Settings and option lists: how to add one
- **A setting:** in your module's migration, insert a `setting_definition` row (`key` = `<module>.<name>`, `value_type` BOOLEAN / INTEGER / LIST, `list_code` for LIST, `default_value`, `min_value` / `max_value`, `sort_order`). Mark a default nobody has confirmed with ⚠ in the migration comment. Read it with `settingsFacade.number("stock.near_expiry_days")`. It shows on the configuration step automatically.
- **An option list:** insert `lookup_option` rows (`list_code`, upper-case `code`, `label`, `sort_order`). Read with `lookupLists.options("drug_schedule")`, validate with `contains`. Never query `lookup_option` from another module.
- **Not covered yet:** decimal / money settings, per-branch values (`item_branch_setting`), tenant-specific option lists, and effective dating. Rates and statutory values are effective-dated in their own tables (taxation `tax_rate`, `statutory_setting`), not here. The general Settings screen and its endpoints come with the P2 settings task; until then tenants change settings on the configuration step.

## Error codes
TENANCY_STATE_UNKNOWN (400), TENANCY_OPTION_INVALID (400), TENANCY_GSTIN_REQUIRED / TENANCY_GSTIN_NOT_ALLOWED / TENANCY_GSTIN_INVALID / TENANCY_GSTIN_STATE_MISMATCH / TENANCY_PAN_GSTIN_MISMATCH (400), TENANCY_LICENCE_REQUIRED / TENANCY_LICENCE_EXPIRY_REQUIRED / TENANCY_LICENCE_EXPIRED / TENANCY_FSSAI_INVALID (400), TENANCY_BRANCH_STATE_MISMATCH (400), TENANCY_BRANCH_CODE_TAKEN (409), TENANCY_BRANCH_NOT_FOUND (404), TENANCY_FY_START_INVALID / TENANCY_BOOKS_START_OUTSIDE_FY (400), TENANCY_SETTING_UNKNOWN / TENANCY_SETTING_INVALID (400), TENANCY_STEP_UNKNOWN (404), TENANCY_STEP_REQUIRED / TENANCY_STEP_ORDER / TENANCY_ALREADY_LIVE / TENANCY_NOT_READY (409), TENANCY_GO_LIVE_DATE_INVALID (400), TENANCY_FY_NOT_FOUND / TENANCY_DOC_TYPE_UNKNOWN / TENANCY_NUMBER_SERIES_TOO_LONG / TENANCY_NUMBER_SERIES_VALUE_TOO_LARGE (400), TENANCY_NUMBER_SERIES_NOT_FOUND (404), TENANCY_NUMBER_SERIES_EXISTS / _PREFIX_TAKEN / _LOCKED / _NEXT_LOWER / _MISSING / _INACTIVE / _EXHAUSTED (409), TENANCY_BRANCH_NOT_ALLOWED, TENANCY_FY_CLOSED, TENANCY_EDITION_REQUIRED

## Module rules
1. Number series allocation locks the series row (one atomic UPDATE … RETURNING) inside the document transaction.
2. Device number-series blocks are allocated here for sync.
3. GSTIN first two digits must match company state code.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
