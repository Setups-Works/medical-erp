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

## Built so far (03-12-2026, Purchase orders support, Hub BE #1102)
- `V202612031600` adds the `document_type` option `PO` (Purchase order). `tenancy.api.FinancialYearLookup.forBranchOn(branchId, date)` -> the financial year of the branch's company that contains the date (id, start, end), for modules that number documents (purchase orders use it with `NumberSeriesFacade.next`). Still no default series is created for any document type.

## Built so far (P2, Settings home, Hub BE #1074, 02-12-2026)
- `V202612021200__tenancy_settings_page.sql`: `setting_definition` gains `label`, `help`, `group_code` (the 5 existing keys backfilled); groups are the platform list `setting_group` (STOCK "Stock", PRICING "Pricing and rounding", PRINTING "Printing"), so labels and order are data. New settings: `stock.expiry_block_days` (INTEGER 0..365, default 0 = block only expired stock, INV-04) and `pricing.mrp_inclusive` (BOOLEAN, default true, CALCULATIONS.md §2); both defaults are ⚠ for Prakalya to confirm. Settings are ordered by `sort_order` inside their group.
- Permissions `tenancy.settings.view` (OWNER, BRANCH_MANAGER, ADMIN) and `tenancy.settings.manage` (OWNER, ADMIN).
- `GET /api/v1/settings` -> `{ groups: [{ code, label, settings: [{ key, label, help, type, listCode, options: [{code,label}], defaultValue, min, max, value }] }], version }` (ETag = version; groups without settings are left out; values are text: "true"/"false", a whole number, or an option code). `PUT /api/v1/settings` `{ values: { key: "text" } }` is partial, needs `If-Match` (428 without, 409 `COMMON_VERSION_CONFLICT` when stale) and answers the whole page again. Unknown key 400 `TENANCY_SETTING_UNKNOWN`, bad value 400 `TENANCY_SETTING_INVALID`, both with `field` = the key; one bad key rejects the whole save. `SettingsPageService` + `SettingsController`; typing and validation are `TenantSettingsService.requireValid` (also used by onboarding's configuration step: one rule for both).
- **Version** = sum of `version + 1` over the tenant's `tenant_setting` rows (`TenantSettingRepository.settingsVersion`; 0 while nothing is stored). It rises whenever a setting is first stored or changed (onboarding's save included), never otherwise. A value equal to the current one (stored or default) is skipped: no row, no version bump, no audit entry. Audit entity SETTINGS, before / after = only the changed keys.
- Not built: per-branch values, print-format defaults per document type, decimal / money settings.

## Built so far (P2, Billing preferences, Hub BE #1029, 05-12-2026)
- `V202612051700__tenancy_billing_preferences.sql`: `setting_definition` gains the **TEXT** value type (`max_value` = longest text, 1..1000) and an optional `pattern` (regex a non-empty value must match; only for TEXT). New settings: `stock.low_stock_alerts`, `pricing.loose_sale`, `pricing.max_discount_percent` (0..100, default 100 = no cap; a role's own limit is separate), and in PRINTING `invoice.header_lines` (200), `invoice.terms` (500), `invoice.bank_details` (300), `invoice.upi_id` (100, UPI VPA pattern from VALIDATION_AND_BUSINESS_RULES.md), `invoice.declaration` (300). All text defaults are empty; the bools default on. ⚠ Defaults are for Prakalya to confirm.
- TEXT rule (`TenantSettingsService.isValid`): length <= max, no spaces at the ends, no control characters except a line break, empty always allowed, pattern when not empty. `SettingsFacade.text(key)` reads it. The request maps in `ConfigurationRequest` / `SaveSettingsRequest` allow values up to 1000 characters; the definition's own limit is the real check.
- `GET /api/v1/onboarding/options` -> each `settings[]` entry now also carries `label`, `help`, `groupCode`, `pattern` (the step groups and labels the form from data, like the Settings page); the Settings page items gain `pattern`.
- Not built: logo and signature images (need the files module), terms "starter set", WhatsApp / SMS / email sender set-up (ADM-01, postponed by design), per-document-type print formats. Numbering stays in `/api/v1/number-series` and the discount cap per role in the Settings page; the step links to them.

## Settings and option lists: how to add one
- **A setting:** in your module's migration, insert a `setting_definition` row (`key` = `<module>.<name>`, `value_type` BOOLEAN / INTEGER / LIST / TEXT (TEXT: `max_value` = longest text, optional `pattern`), `list_code` for LIST, `default_value`, `min_value` / `max_value`, `sort_order`). Mark a default nobody has confirmed with ⚠ in the migration comment. Read it with `settingsFacade.number("stock.near_expiry_days")`. Also give it `label`, `help` and `group_code` (a `setting_group` code; add a `lookup_option` row for a new group): it then shows on the onboarding configuration step and the Settings page automatically.
- **An option list:** insert `lookup_option` rows (`list_code`, upper-case `code`, `label`, `sort_order`). Read with `lookupLists.options("drug_schedule")`, validate with `contains`. Never query `lookup_option` from another module.
- **Not covered yet:** decimal / money settings, per-branch values (`item_branch_setting`), tenant-specific option lists, and effective dating. Rates and statutory values are effective-dated in their own tables (taxation `tax_rate`, `statutory_setting`), not here. The Settings page (`/api/v1/settings`) is built (see above).
- Excel import templates (V202612051800, PLT-32): `ImportTemplatesController` (`/api/v1/imports/templates`, `/templates/{code}/download`, `/templates/{code}/validate`, `/jobs/{jobId}/failed-rows`), `ImportWorkbookEngine` (Apache POI: grey hints, tooltips <= 255 chars, defaults, hidden locked `_MasterData` tab fed from `lookup_option` + `state`, STOP validations, row-numbered error table, failed-rows-only `.xlsx` re-download), `import_template_job` table (RLS). Permissions `imports.template.view|validate`.

## Error codes
TENANCY_STATE_UNKNOWN (400), TENANCY_OPTION_INVALID (400), TENANCY_GSTIN_REQUIRED / TENANCY_GSTIN_NOT_ALLOWED / TENANCY_GSTIN_INVALID / TENANCY_GSTIN_STATE_MISMATCH / TENANCY_PAN_GSTIN_MISMATCH (400), TENANCY_LICENCE_REQUIRED / TENANCY_LICENCE_EXPIRY_REQUIRED / TENANCY_LICENCE_EXPIRED / TENANCY_FSSAI_INVALID (400), TENANCY_BRANCH_STATE_MISMATCH (400), TENANCY_BRANCH_CODE_TAKEN (409), TENANCY_BRANCH_NOT_FOUND (404), TENANCY_FY_START_INVALID / TENANCY_BOOKS_START_OUTSIDE_FY (400), TENANCY_SETTING_UNKNOWN / TENANCY_SETTING_INVALID (400, `field` = the setting key), COMMON_VERSION_CONFLICT (409), COMMON_PRECONDITION_REQUIRED (428), TENANCY_STEP_UNKNOWN (404), TENANCY_STEP_REQUIRED / TENANCY_STEP_ORDER / TENANCY_ALREADY_LIVE / TENANCY_NOT_READY (409), TENANCY_GO_LIVE_DATE_INVALID (400), TENANCY_FY_NOT_FOUND / TENANCY_DOC_TYPE_UNKNOWN / TENANCY_NUMBER_SERIES_TOO_LONG / TENANCY_NUMBER_SERIES_VALUE_TOO_LARGE (400), TENANCY_NUMBER_SERIES_NOT_FOUND (404), TENANCY_NUMBER_SERIES_EXISTS / _PREFIX_TAKEN / _LOCKED / _NEXT_LOWER / _MISSING / _INACTIVE / _EXHAUSTED (409), TENANCY_BRANCH_NOT_ALLOWED, TENANCY_FY_CLOSED, TENANCY_EDITION_REQUIRED

## Module rules
1. Number series allocation locks the series row (one atomic UPDATE … RETURNING) inside the document transaction.
2. Device number-series blocks are allocated here for sync.
3. GSTIN first two digits must match company state code.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
