# Module `tenancy` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P1–P2 · **Features:** PLT-01…05, PLT-13

## Purpose
Tenant, company, branch, financial year, number series, tenant settings, edition guard.

## Owns tables
tenant, company, branch, financial_year, number_series, tenant_setting; platform lists `lookup_option`, `setting_definition`, `practice_tour_step`; `practice_session`, `practice_progress`

## Public API (`tenancy.api`)
Built: `TenantFacade`, `BranchDirectory`, `OnboardingSteps`, `GoLiveCheck` SPI, `SettingsFacade` (`flag` / `number` / `option`), `LookupLists` (`options`, `contains`). `NumberSeriesFacade` (`next(branchId, docType, fyId, deviceId)`), `CompanyDirectory` (`registrations()`: the current tenant's companies with GSTIN, registration type + label, state code + name, PAN, primary; read-only, no permission check, used by the taxation GST configuration page). Planned: `BranchFacade`, `EditionGuard`. `TenantContext` lives in shared `security`.

## Events published
BranchCreated, FinancialYearClosed

## Allowed dependencies
audit::api (records set-up changes: business, company, licences, branches, books, settings, skips, go-live) · files::api (photos of the firm's own licences)

## Built so far (P1, 26-11-2026)
- `tenant` (V202611261700). `TenantFacade` (api): `isActive`, `createTenant`.
- `state` lookup (GST state codes, seeded, effective-dated) and sign-up columns on `tenant` (V202611262000). `TenantFacade`: `createTenant(NewTenant)`, `findBySignupKey`, `activeStates`, `isActiveState`.
- Tenant isolation (#7): `security/TenantContext` (+ `TenantContextFilter` from the token's `tid`), `TenantAwareDataSource` sets `app.tenant_id` / `app.rls_bypass` per connection, RLS policies on every tenant table (V202611262100), app connects as non-owner `meno_app`; `CrossTenantSupport` test helper + `RowLevelSecurityTest`. Not built: Hibernate filter (repositories name the tenant explicitly instead).
- Licence photos (V202701022000, MOB-12): `OwnLicenceScanService`, `PUT` / `GET /api/v1/onboarding/licences/{kind}/scan` (PDF, JPEG or PNG, 5 MB, never required, also after go-live); `Licences.scanned` lists the kinds that have one. Codes TENANCY_LICENCE_NOT_FOUND, TENANCY_LICENCE_SCAN_NOT_FOUND (404).
- Onboarding (V202611262300): `OnboardingService` + `/api/v1/onboarding/*` — checklist/resume, options, business, company & GST, licences, branches, books, configuration, skip, go-live readiness + go-live. `GoLiveCheck` SPI in `tenancy.api` (identity contributes OWNER_EMAIL_VERIFIED); `TenantWentLive` event. Permissions `tenancy.onboarding.view|manage`. Not yet: GSTIN fetch on the company step (call `/api/v1/gstin-verifications`), logo, data / devices / plan / practice steps.
- Team step (27-11-2026): `onboarding_step` TEAM available (V202611271201); data lives in identity (invitations). `tenancy.api.BranchDirectory` (branch list for other modules) and `tenancy.api.OnboardingSteps.markDone` (implemented by `OnboardingService`; no-op once live) let identity mark the step without tenancy depending on it. `TenantFacade.displayName`.

- Configuration framework (Hub #460, 01-12-2026): `SettingsFacade` and `LookupLists` (api), both implemented by `TenantSettingsService`, which also owns typing and validation for the configuration step (one rule for save and read). Reads are always for the current tenant (`TenantContext`; no tenant parameter, so RLS can't silently turn another tenant's read into defaults); unknown key or wrong type → `IllegalArgumentException`; a stored value that no longer fits its definition → `IllegalStateException` instead of being used. No schema change.

## Built so far (P2, Number series, Hub BE #1070, 02-12-2026)
- `V202612020900__tenancy_number_series.sql`: `number_series` (see DATA_MODEL.md) with composite foreign keys to `branch` and
  `financial_year` (both gained `unique (id, tenant_id)`), RLS, version, audit columns, `issued_count` / `last_issued_at` (set by the
  allocator), CHECKs for the prefix shape, padding 1–9, `next_value` range and the 16-character limit, unique per scope and unique
  `(tenant_id, prefix, fy_id)`. Platform list `document_type` (`lookup_option`): INV Sales invoice, PUR Purchase invoice, SR Sales return,
  PR Purchase return, CN Credit note, DN Debit note, RCPT Receipt (the codes FEATURES.md PLT-05 names; the module that creates another
  document adds its row). **No series were seeded then** (they are since V202612320700). `device_id` is a plain nullable uuid: there is no device table yet.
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
- ADR-0034: `NumberSeriesFacade.forDevice` makes a computer's own series on demand (`meno.numbering.device`), and `issued` records a number that computer gave out (`TENANCY_DEVICE_NUMBER_INVALID` when it isn't its own).
- **Default series** (V202612320700): `DefaultNumberSeries.addMissing` runs when a branch or the books are saved (onboarding and Branches page) and
  calls the SQL function `add_default_number_series`. A migration that adds a `document_type` ends with
  `select add_default_number_series(id, null, now()) from tenant` so existing branches get it. Starting a year copies the active series.
- Not built: any consumer of the
  allocator (no documents exist yet), an editable per-document-type default prefix.

## Built so far (03-12-2026, Purchase orders support, Hub BE #1102)
- `V202612031600` adds the `document_type` option `PO` (Purchase order). `tenancy.api.FinancialYearLookup.forBranchOn(branchId, date)` -> the financial year of the branch's company that contains the date (id, start, end), for modules that number documents (purchase orders use it with `NumberSeriesFacade.next`). Still no default series is created for any document type. `latestStart(tenant, day)` is the start of the latest year begun by a day. `tenancy.api.FinancialYears` is how year closing (accounting) reads, starts, closes and reopens a year.

## Built so far (P2, Settings home, Hub BE #1074, 02-12-2026)
- `V202612021200__tenancy_settings_page.sql`: `setting_definition` gains `label`, `help`, `group_code` (the 5 existing keys backfilled); groups are the platform list `setting_group` (STOCK "Stock", PRICING "Pricing and rounding", PRINTING "Printing"), so labels and order are data. New settings: `stock.expiry_block_days` (INTEGER 0..365, default 0 = block only expired stock, INV-04) and `pricing.mrp_inclusive` (BOOLEAN, default true, CALCULATIONS.md §2); both defaults are ⚠ for Prakalya to confirm. Settings are ordered by `sort_order` inside their group.
- Permissions `tenancy.settings.view` (OWNER, BRANCH_MANAGER, ADMIN) and `tenancy.settings.manage` (OWNER, ADMIN).
- `GET /api/v1/settings` -> `{ groups: [{ code, label, settings: [{ key, label, help, type, listCode, options: [{code,label}], defaultValue, min, max, value }] }], version }` (ETag = version; groups without settings are left out; values are text: "true"/"false", a whole number, or an option code). `PUT /api/v1/settings` `{ values: { key: "text" } }` is partial, needs `If-Match` (428 without, 409 `COMMON_VERSION_CONFLICT` when stale) and answers the whole page again. Unknown key 400 `TENANCY_SETTING_UNKNOWN`, bad value 400 `TENANCY_SETTING_INVALID`, both with `field` = the key; one bad key rejects the whole save. `SettingsPageService` + `SettingsController`; typing and validation are `TenantSettingsService.requireValid` (also used by onboarding's configuration step: one rule for both).
- **Version** = sum of `version + 1` over the tenant's `tenant_setting` rows (`TenantSettingRepository.settingsVersion`; 0 while nothing is stored). It rises whenever a setting is first stored or changed (onboarding's save included), never otherwise. A value equal to the current one (stored or default) is skipped: no row, no version bump, no audit entry. Audit entity SETTINGS, before / after = only the changed keys.
- Not built: per-branch values, print-format defaults per document type, decimal / money settings.

## Built so far (P2, Billing preferences, Hub BE #1029, 05-12-2026)
- `V202612052000__tenancy_billing_preferences.sql`: `setting_definition` gains the **TEXT** value type (`max_value` = longest text, 1..1000) and an optional `pattern` (regex a non-empty value must match; only for TEXT). New settings: `stock.low_stock_alerts`, `pricing.loose_sale`, `pricing.max_discount_percent` (0..100, default 100 = no cap; a role's own limit is separate), and in PRINTING `invoice.header_lines` (200), `invoice.terms` (500), `invoice.bank_details` (300), `invoice.upi_id` (100, UPI VPA pattern from VALIDATION_AND_BUSINESS_RULES.md), `invoice.declaration` (300). All text defaults are empty; the bools default on. ⚠ Defaults are for Prakalya to confirm.
- TEXT rule (`TenantSettingsService.isValid`): length <= max, no spaces at the ends, no control characters except a line break, empty always allowed, pattern when not empty. `SettingsFacade.text(key)` reads it. The request maps in `ConfigurationRequest` / `SaveSettingsRequest` allow values up to 1000 characters; the definition's own limit is the real check.
- `GET /api/v1/onboarding/options` -> each `settings[]` entry now also carries `label`, `help`, `groupCode`, `pattern` (the step groups and labels the form from data, like the Settings page); the Settings page items gain `pattern`.
- Not built: logo and signature images (need the files module), terms "starter set", WhatsApp / SMS / email sender set-up (ADM-01, postponed by design), per-document-type print formats. Numbering stays in `/api/v1/number-series` and the discount cap per role in the Settings page; the step links to them.

## Practice mode (AUT-12, `/onboarding/practice`, Hub BE #1160, `V202612061100`, `V202612303600`)
- **The practice company is its own tenant**, one per practice session (`practice_session.practice_tenant_id`, `tenant_sandbox.kind = 'TOUR'`). No query crosses tenants, so its documents can't reach the real reports, GST, stock or number series, and no master or document needs a practice flag. Never add one.
- `PracticeCompanyService.create`: tenant (marked live), unregistered company with a made-up PAN (never the shop's GSTIN), one branch, financial year, one number series per document type, chart of accounts (`CompanySetUp`), then every `tenancy.api.PracticeSeeder` in `@Order` (taxation 10, catalog 20, party 30, inventory 40). All in one transaction opened inside `TenantContext.callAsSystem`. Sample data: platform lists `practice_sample_item`, `practice_sample_party` (made-up names only).
- **Tour**: a step with a `tenancy.api.PracticeCheck` (purchase, sales, returns) is done when its document is posted in the practice company; completing it by hand before that is 409 `PRACTICE_STEP_NOT_DONE`. A step without one (DAY_BOOK) is marked by the screen. New step = row in `practice_tour_step` + a check in the module that owns the document + a page in the web's `TOUR_ROUTE`.
- `GET /api/v1/onboarding/practice`, `POST /start`, `/steps/{code}/complete`, `/end` answer with the whole state; `inside` says the caller is in the practice company, where they answer for the real business but start and end are refused (409 `PRACTICE_INSIDE`). `PracticeService` has no `@Transactional`: it touches two tenants, so each piece opens its own transaction in the scope it needs.
- Opening it: `POST /api/v1/auth/practice` (auth) gives an access token only; the refresh cookie stays the real business's.
- **End or go-live closes the company (suspended); it is not erased**: the stock ledger and posted documents refuse deletes. One active session per business; starting again makes a new company. No start once the business is live.
- Permissions `tenancy.practice.view` (OWNER, ADMIN, BRANCH_MANAGER, PHARMACIST, BILLING_OPERATOR) and `.manage` (OWNER, ADMIN, BRANCH_MANAGER). Inside the practice company everyone is its owner.
- `PracticeCompanies.isPractice(tenantId)`: bills print "PRACTICE - NOT A TAX INVOICE" without a QR, and the public verification refuses them. Platform counts leave TOUR companies out.

## Settings and option lists: how to add one
- **A setting:** in your module's migration, insert a `setting_definition` row (`key` = `<module>.<name>`, `value_type` BOOLEAN / INTEGER / LIST / TEXT (TEXT: `max_value` = longest text, optional `pattern`), `list_code` for LIST, `default_value`, `min_value` / `max_value`, `sort_order`). Mark a default nobody has confirmed with ⚠ in the migration comment. Read it with `settingsFacade.number("stock.near_expiry_days")`. Also give it `label`, `help` and `group_code` (a `setting_group` code; add a `lookup_option` row for a new group): it then shows on the onboarding configuration step and the Settings page automatically.
- **An option list:** insert `lookup_option` rows (`list_code`, upper-case `code`, `label`, `sort_order`). Read with `lookupLists.options("drug_schedule")`, validate with `contains`. Never query `lookup_option` from another module.
- **Not covered yet:** decimal / money settings, per-branch values (`item_branch_setting`), tenant-specific option lists, and effective dating. Rates and statutory values are effective-dated in their own tables (taxation `tax_rate`, `statutory_setting`), not here. The Settings page (`/api/v1/settings`) is built (see above).
- Excel import templates (V202612051800, PLT-32): `ImportTemplatesController` (`/api/v1/imports/templates`, `/templates/{code}/download`, `/templates/{code}/validate`, `/jobs/{jobId}/failed-rows`), `ImportWorkbookEngine` (Apache POI: grey hints, tooltips <= 255 chars, defaults, hidden locked `_MasterData` tab fed from `lookup_option` + `state`, STOP validations, row-numbered error table, failed-rows-only `.xlsx` re-download), `import_template_job` table (RLS). Permissions `imports.template.view|validate`.

## Error codes
PRACTICE_ALREADY_ACTIVE / PRACTICE_NOT_ACTIVE / PRACTICE_STEP_NOT_AVAILABLE (409), PRACTICE_STEP_UNKNOWN (404). TENANCY_STATE_UNKNOWN (400), TENANCY_OPTION_INVALID (400), TENANCY_GSTIN_REQUIRED / TENANCY_GSTIN_NOT_ALLOWED / TENANCY_GSTIN_INVALID / TENANCY_GSTIN_STATE_MISMATCH / TENANCY_PAN_GSTIN_MISMATCH (400), TENANCY_LICENCE_REQUIRED / TENANCY_LICENCE_EXPIRY_REQUIRED / TENANCY_LICENCE_EXPIRED / TENANCY_FSSAI_INVALID (400), TENANCY_BRANCH_STATE_MISMATCH (400), TENANCY_BRANCH_CODE_TAKEN (409), TENANCY_BRANCH_NOT_FOUND (404), TENANCY_FY_START_INVALID / TENANCY_BOOKS_START_OUTSIDE_FY (400), TENANCY_SETTING_UNKNOWN / TENANCY_SETTING_INVALID (400, `field` = the setting key), COMMON_VERSION_CONFLICT (409), COMMON_PRECONDITION_REQUIRED (428), TENANCY_STEP_UNKNOWN (404), TENANCY_STEP_REQUIRED / TENANCY_STEP_ORDER / TENANCY_ALREADY_LIVE / TENANCY_NOT_READY (409), TENANCY_GO_LIVE_DATE_INVALID (400), TENANCY_FY_NOT_FOUND / TENANCY_DOC_TYPE_UNKNOWN / TENANCY_NUMBER_SERIES_TOO_LONG / TENANCY_NUMBER_SERIES_VALUE_TOO_LARGE (400), TENANCY_NUMBER_SERIES_NOT_FOUND (404), TENANCY_NUMBER_SERIES_EXISTS / _PREFIX_TAKEN / _LOCKED / _NEXT_LOWER / _MISSING / _INACTIVE / _EXHAUSTED (409), TENANCY_BRANCH_NOT_ALLOWED, TENANCY_FY_CLOSED, TENANCY_EDITION_REQUIRED

## Firms and branch settings (PLT-02, PLT-03, V202612073000)
- `FirmController` `/api/v1/firms` (+ `/options`, `PATCH /{id}/active`) and `BranchController` `/api/v1/branches` (+ `/options`, `PUT /{id}/licences`). Services `FirmService`, `BranchAdminService`; shared GSTIN / PAN / registration rules in `CompanyRules` (also used by onboarding `saveCompany`).
- Permissions `tenancy.firm.view|manage`, `tenancy.branch.view|manage` (OWNER all; BRANCH_MANAGER `tenancy.branch.view`). Edit / switch with `If-Match`; another tenant's id is 404.
- Edition: `EditionService` / `api.TenantEdition` and `GET /api/v1/me/edition` (every signed-in person). First set from the business type through the drug licences it needs (`business_type_licence`: retail only = RETAIL, wholesale only = WHOLESALE, else BOTH) by onboarding and the company profile whenever the type changes; the owner overrides it under Firms. A business with a retail and a wholesale firm is BOTH. It picks menus and the landing page; it is not a permission.
- DB: `company.edition` (lookup list `edition`), `company.active`, `branch.phone|email`, `gstin_check_character_ok()` + `ck_company_gstin_check` (NOT VALID: new rows only), composite FKs `(tenant_id, company_id)`, unique `ux_licence_branch_kind`.
- New codes: TENANCY_FIRM_NOT_FOUND / _GSTIN_TAKEN / _REGISTRATION_LOCKED / _HAS_BRANCHES / _PRIMARY / TENANCY_FIRM_INACTIVE, TENANCY_LICENCE_DUPLICATE. Builder's rules, Prakalya to confirm: registration and GSTIN are fixed once a GSTIN exists; the main firm can't be switched off; a firm with branches can't be switched off; one licence of a kind per branch.

## Company profile (/admin/company, PLT-01 / PLT-02, Hub BE #1284, V202612121900)
- `CompanyProfileController` `/api/v1/company-profile` (+ `/options`), `CompanyProfileService`. Edits the business name and business profile (`tenant`) and the main firm's legal name, trade name, address and contact (primary `company`) after set-up; onboarding refuses these once the business is live.
- Permissions `tenancy.company.view|manage`, OWNER only (PAGES.md "OW"). `PUT` needs `If-Match`: one version = tenant version + main firm version (each only goes up). A save with no changes keeps the version and writes no audit entry; audit entities BUSINESS (name, profile) and COMPANY (firm), before / after of the changed values only.
- Rules chosen by the builder, Prakalya to confirm: the main firm's registration (type, GSTIN, PAN, state) never changes here (a new GSTIN is a new firm: Firms); the profile choices are codes from the same platform lists as onboarding; the tenant name is 1-200 characters, `ck_tenant_name`.
- Codes: TENANCY_COMPANY_NOT_FOUND (404, set-up not finished), TENANCY_OPTION_INVALID, COMMON_VERSION_CONFLICT. Tests: `CompanyProfileIntegrationTest` (incl. cross-tenant and permission), e2e `admin-company.spec.ts`.
- Not built (later phases): editing the firm's registration.

## Module rules
1. Number series allocation locks the series row (one atomic UPDATE … RETURNING) inside the document transaction.
2. Device number-series blocks are allocated here for sync.
3. GSTIN first two digits must match company state code.

Also follow `backend/marunthagam-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.

## Onboarding data step (/onboarding/data, AUT-10, Hub #1286, V202612131600)
`POST /api/v1/onboarding/data {path}` (`tenancy.onboarding.manage`): `path` is an option of the platform list `onboarding_data_path` (START_FRESH, TEMPLATES, MIGRATE; see `/options`), 400 `TENANCY_OPTION_INVALID` otherwise, 409 once live. It marks the DATA step done and writes an ONBOARDING audit entry; it stores no data. The imports themselves are Import centre jobs (`imports` module). The step is `available` from this migration.

## Built: set-up help (AUT-14, Hub BE #1322 / FE #1323, V202612171700)
**Since V202612314300 staff handle the calls** (`platform/AGENTS.md`): a request goes REQUESTED -> SCHEDULED (helper name and time, shown to the owner) -> DONE, or CANCELLED by the owner while open; REQUESTED and SCHEDULED both count as the one open request. Support uses a VIEW or ASSIST grant only through the read-only session of PLT-15; a PARTNER grant opens nothing yet.
**The owner's side only. A grant is a consent record: nothing reads or changes tenant data because of it.** No platform endpoint, no BYPASSRLS role, no connection role, no impersonation was added (`HelpIntegrationTest.aGrantOpensNoWayToReadData` asserts no `/api/v1/platform` route mentions help or support).
- Tables (DATA_MODEL.md): `help_call_request`, `support_access_grant`, `support_access_event`. `HelpController` `/api/v1/onboarding/help`, `HelpService`, `HelpStore` (JDBC), `HelpProperties` (`meno.tenancy.help.*` in application.yml: zone, `call-windows` code + label, `max-advance-days` 30, `min-hours` 1, `default-hours` 24, `max-hours` 168, history / page sizes). Enums `SupportScope` (VIEW, ASSIST) and `SupportGrantee` (SUPPORT, PARTNER) mirror the CHECKs.
- Endpoints: `GET /` (whole state: callRequest, activeGrant, grants, events page 1, eventsTotal, partner, limits, chat.available=false, serverTime), `GET /support-events?page&size`, `POST /call-requests` (201), `POST /call-requests/{id}/cancel` (If-Match), `POST /support-access` `{scope, grantedToKind, hours, note}` (201; scope and grantedToKind both required, nothing is defaulted), `POST /support-access/{id}/revoke` (If-Match). Every command answers the whole state. `Idempotency-Key` is accepted and not stored (this is not money or stock): a repeat is refused with 409 while the first is open / active.
- Permissions `tenancy.help.view|manage`, OWNER only by default (like `tenancy.onboarding.*`; a tenant's role override could delegate them, as for any permission). Checked in `HelpService`. Works after go-live too.
- Codes: TENANCY_HELP_CALL_DATE_INVALID / _WINDOW_INVALID / TENANCY_SUPPORT_ACCESS_HOURS_INVALID / _NO_PARTNER (400), TENANCY_HELP_CALL_NOT_FOUND / TENANCY_SUPPORT_ACCESS_NOT_FOUND (404, also another business's), TENANCY_HELP_CALL_ALREADY_OPEN / _NOT_OPEN, TENANCY_SUPPORT_ACCESS_ALREADY_ACTIVE / _NOT_ACTIVE, COMMON_VERSION_CONFLICT (409), COMMON_PRECONDITION_REQUIRED (428), TENANCY_OPTION_INVALID (language).
- Audit: entities `CALL_REQUEST` (CREATE, CANCEL) and `SUPPORT_ACCESS_GRANT` (GRANT, REVOKE). Only the note's length is audited, never its text. Time passing (settling an ACTIVE row to EXPIRED) is nobody's action and is not audited.
- Partner: sign-up already stores `tenant.partner_code`. The page shows it read-only; `linked` = a PARTNER grant is active now. A PARTNER grant stores the code string (`partner_code`) only. There is no partner master or table; none was invented. 400 `_NO_PARTNER` when the business has no code.
- Rules (mine, Prakalya / Nitheesh to confirm): one open (REQUESTED) call request and one active grant per business (409 + partial unique indexes); a call day is today..+30 days (config) in the configured zone, a window code from config, phone a 10-digit mobile stored `+91…`, note <= 300 without control characters, language optional from the `language` list; grant hours 1..168 (config; DB hard ceiling 720), note <= 200; **active is always `status = ACTIVE and expires_at > now()` by the database clock**, start / expiry / time left are computed in SQL, never taken from the client; an ACTIVE row past its time is settled to EXPIRED before a new grant (the trigger allows that only once `expires_at <= now()`), so it never blocks; a grant is immutable except revoke (trigger refuses any other column change and any delete); revoke is final and only while active; "extend" = a new grant after the old one ended; a cancelled call request stays as history; a call request for a day that has passed stays open until the owner cancels it (no staff process closes it yet).
- `support_access_event` is append-only (row triggers + truncate trigger) and **written only by future staff tooling**: RLS lets the tenant `select` its own rows and allows `insert` only in the system / bypass context, so a signed-in business user cannot forge one; no update / delete policy exists. Nothing in this module writes it (tests do, in system context).
- **Contract for any support console that uses a grant.** Before it may do anything on a tenant's behalf it must, on EVERY call: (1) load that tenant's grant and require `status = 'ACTIVE' and expires_at > now()` (database clock); (2) require the grant's scope to cover the call (VIEW: reads only; ASSIST: reads and the changes the console allows); (3) for a PARTNER grant, act only as that partner; (4) write one `support_access_event` row for the call (`grant_id`, staff display name, `action`, entity, one-line summary), in the same transaction; no event, no call; (5) live only under `/api/v1/platform/*` with the separate connection role (MULTI_TENANCY.md), never through the tenant API; (6) never extend a grant: the owner makes a new one.
- Not built: the support console / any tool that changes data under a grant, staff booking calendar and slot picker, confirmation messages (email / WhatsApp), chat, partner master and partner dashboards, extending a grant. The web page says each of these.
- Tests: `HelpIntegrationTest` (Testcontainers, incl. cross-tenant, 401 / 403 for every non-owner role, lifecycle, one-active in service and DB, expiry from the DB clock with a directly inserted past grant, revoke final, immutability triggers, append-only events), `HelpPropertiesTest`.

## Built: licence expiry alert (NTF-05, 18-12-2026)
`LicenceExpiryAlertSource` (LICENCE_EXPIRY) over `LicenceAlertStore`: the business's own `licence` rows ending within the rule's days, one warning while running out and one critical once expired; recipients `tenancy.firm.manage` (found through `notification.api.AlertRecipients`, because tenancy cannot depend on identity). Module now depends on `notification::api`. Rules: R-62.

## Built: warehouses (MKT-06 list, CAT-27, Hub #1176, 18-12-2026)
`warehouse` (V202612182000: branch-owned, `code` unique per branch upper-case, `name` unique per branch ignoring case, `cold_room`, `is_active`; RLS, audit columns, version). `GET|POST /api/v1/warehouses`, `PUT /api/v1/warehouses/{id}` (If-Match, whole set of values, the branch never changes, unchanged save keeps the version and writes no audit entry; never deleted, made inactive). Permissions `tenancy.warehouse.view` / `.manage` (OWNER, BRANCH_MANAGER, INVENTORY_MANAGER). Errors `TENANCY_WAREHOUSE_NOT_FOUND`, `TENANCY_BRANCH_NOT_FOUND` (404, also another business's), `TENANCY_WAREHOUSE_NAME_TAKEN`, `TENANCY_WAREHOUSE_CODE_TAKEN` (409). Audit entity WAREHOUSE. Other modules read through `api/WarehouseDirectory` (active list, find by id). Screen: `/inventory/warehouses`. Test: `WarehouseIntegrationTest`.
Location-level stock and moves between warehouses are built in the `inventory` module (V202612191420, see inventory/AGENTS.md; the move checks warehouses through the `warehouse` table owned here, same branch and active). Not built: racks inside a warehouse, a default warehouse per branch, receipts and sales choosing a warehouse.

## Built so far (20-12-2026, Warehouse settings, Hub BE #1362 / FE #1363, MKT-06)
- `V202612201100__tenancy_warehouse_settings.sql`: `branch_warehouse_setting` (see DATA_MODEL.md) and permission `tenancy.warehousesetting.manage` (OWNER, BRANCH_MANAGER; codes allow only three segments, so no `.settings.`).
- `GET /api/v1/warehouse-settings` (every branch: `activeWarehouses`, `defaultInWarehouseId`, `defaultOutWarehouseId`, `version`, 0 when the branch has no row) and `PUT /api/v1/warehouse-settings/{branchId}` (`{ defaultInWarehouseId?, defaultOutWarehouseId? }`, If-Match = version, null clears). `WarehouseSettingService` + `WarehouseSettingStore` (JDBC) + `WarehouseSettingController`; audit entity `WAREHOUSE_SETTING`, before / after = changed ids; unchanged save keeps the version and writes no audit entry.
- Rules (mine, Prakalya to confirm): a default is an active warehouse of the same branch (400 `TENANCY_DEFAULT_WAREHOUSE_INVALID`, also a composite FK); a warehouse that is a branch default cannot be made inactive (409 `TENANCY_WAREHOUSE_IS_BRANCH_DEFAULT`); a medicine's own default (CAT-27) is meant to win over the branch's.
- `WarehouseDirectory.branchDefaults(tenantId, branchId)` for other modules. Not built: purchase receipts and billing actually choosing the default warehouse (they do not pick a warehouse at all yet).

## Plan step (PLT-14)

`PlanStepController` (`/api/v1/subscription`, `/trial`) and `PlanStepService` serve the onboarding Plan step: they read the primary company's edition, call `subscription.api.PlanSelection` and mark step `PLAN` done. The rules live in `subscription` (see its AGENTS.md).

## Period lock (PLT-23, `/finance/period-lock`, 23-12-2026)
- `V202612231850` (DATA_MODEL.md). `PeriodLockService` (also the `tenancy.api.PeriodLocks` bean), `PeriodLockStore`, `PeriodLockController` (`/api/v1/period-locks`): `GET` (companyId, status LOCKED | UNLOCKED | ALL; with the companies and `maxDays`), `POST` (lock: company of the business, From not after To, To not after today, at most `meno.tenancy.period-lock.max-days` (366) days, no overlap with a range still locked: 400 PERIOD_LOCK_COMPANY_INVALID / RANGE_INVALID / FUTURE / TOO_LONG / NOTE_INVALID, 409 PERIOD_LOCK_OVERLAP), `POST /{id}/unlock` (If-Match, reason 3 to 200 characters, the row stays as history: 400 PERIOD_LOCK_REASON_INVALID, 409 PERIOD_LOCK_NOT_LOCKED). `tenancy.periodlock.view|manage|unlock`; audited (`PERIOD_LOCK`).
- Enforcement: `accounting.repository.VoucherBook.insert` calls `PeriodLocks.requireOpen(tenant, branch, date)` (422 `PERIOD_LOCKED`), and for a `*_REVERSAL` voucher also for the original voucher's date, so every document that posts to the books (sale, purchase, receipt, payment, credit / debit and rate notes, interest note, cash entry) is refused and rolled back inside its own transaction; a null branch checks every company. Not covered: documents that move only stock and post no voucher (goods receipts, transfers, stock adjustments), which stay open until their own checks call `PeriodLocks.requireOpen`. Rules are the builder's, confidence C.

## Data health (ADM-14, `/admin/data-health`, Hub BE #1536 / FE #1537)
- `GET /api/v1/data-health` (`audit.datahealth.view`): runs every `tenancy::api` `DataHealthCheck` bean; read only. Rows per check: `meno.data-health.max-rows` (default 50); the total is always the full count.
- Checks live with their tables: stock vs ledger and negative batches (inventory), unbalanced vouchers (accounting), missing HSN (catalog), duplicate parties by GSTIN, mobile or name (party).

- Set-up help chat (AUT-14): `meno.tenancy.help.chat-url` (env `MENO_SUPPORT_CHAT_URL`, https only, blank by default). The page shows "Open support chat" only when it is set.

## Head-office control for chains (PLT-29, `/admin/central-control`, `V202612251000`)
- `CentralControlService` / `CentralControlStore` (`/api/v1/central-control`): `GET` (kinds of central data with record count, changed-since-last-push, last push and outlets waiting; outlets; the override policy), `POST /pushes` (client id, optional outlets, default every outlet except head office; refused with `CENTRAL_NOTHING_CHANGED` when the digest is unchanged and every outlet already has the last push), `GET /pushes` (the log with a status per outlet), `PUT /policy` (which fields an outlet may override; turning a field off deletes its overrides), `GET /records`, `GET|POST /overrides` (only for an allowed field: `CENTRAL_OVERRIDE_NOT_ALLOWED`), `DELETE /overrides/{id}`.
- Masters are already one set per business, so a push is a published version, not a copy: it records the record count and a digest of every row's id and version across the sources named in `central_entity_source` (a new kind of data is a catalogue row). An outlet has the push at once if it has no active computer, otherwise when each has synced after the push (`device.last_sync_at`).
- Not built: the desktop pull that reads the push and the overrides (no pull protocol exists yet; `GET /overrides` is what it will read), and billing, pricing and stock reading an outlet's override value, which each owning module wires when it uses the field.

## Custom fields (PLT-30, `/admin/custom-fields`, `V202612251100`)
- `CustomFieldService` / `CustomFieldController` (`/api/v1/custom-fields`): `GET /options`, `GET` (by target / active), `POST` (client id; key, target and type are fixed once made), `PUT /{id}` (If-Match; name, choices, required / searchable / printable, on or off; a choice already used can't be removed: `CUSTOM_FIELD_CHOICE_IN_USE`), `GET|PUT /values?target&recordId` (typed checks, list value must be a choice, required fields must stay filled, a posted document is locked: `CUSTOM_FIELD_LOCKED`; `printableOnly=true` returns the printable fields that have a value), `GET /search?fieldId&q` (searchable fields only).
- A new kind of record is a `custom_field_target` row (its table and lock expression), not code. The frontend `CustomFieldsCard` is on the medicine and customer detail screens.
- Not built: showing printable values on the invoice print layout and searching the item and party lists by a custom field (the print and list pages call `GET /values?printableOnly=true` and `GET /search` when they adopt it); other record kinds beyond the six targets.

## Clone set-up (PLT-31, `/admin/clone`, `V202612251200`)
- `BranchCloneService` (`/api/v1/branch-clone`): `GET /options`, `GET /preview?sourceBranchId&targetBranchId` (copy / add / left out per kind, changes nothing), `POST` (client id; kinds; nothing is overwritten: a kind the target already holds is left out, series and people are added to), `GET /history`. Each module owns its copy through the `common.branchclone.BranchCloner` SPI: tenancy (number series, warehouses and defaults), sync (printer profiles and counters), catalog (racks), identity (people with access).
- Number series: the prefix is made new for the target (the source branch's code swapped for the target's, else the target's code added) because a prefix can't repeat in a financial year (GST rule 46); counters start at 1; a series that doesn't fit the length limit or clashes is left out and named; a different company uses the year with the same start date, none = left out. Series tied to a computer are not copied.
- Settings, print templates, roles and masters are tenant-wide and already shared by every branch, so they are not copied (the page says so). Not built: copying to a branch that doesn't exist yet (create it on the Branches page first), copying a company's financial years.

## Help and support (ADM-11, ADM-17, `/help`; staff queue on `/platform`)
- Business: `/api/v1/support/**` (`tenancy.support.use`, every role). Staff (queue on the platform home): `/api/v1/platform/support/tickets/**` (`platform.support.manage`).
- Targets come from `support_sla` (per plan code, `*` = any other plan) and are fixed on the ticket when it opens; they are clock hours. An overdue ticket can be escalated once and sorts first in the queue. Attachments and email notices are not built.

## Branding (ADM-20, `/admin/branding`)
- `GET /api/v1/branding` (any signed-in user), `PUT` (`tenancy.branding.manage`). Logo and accent show in the app; the email footer is added to every email through `notification::api OutboundPolicy`.
- The WhatsApp footer is kept for the templates Marunthagam registers with the provider (approved templates cannot be altered at send time). A custom domain is recorded and unique; DNS and certificate are set up outside the repo.

## Screen language (PLT-18)
`MyLanguageService` (`GET|PUT /api/v1/me/language`): the person's own choice (`user_language`), else `tenant.language`, else the first of the `language` option list. The languages the support team calls back in are a separate list, `support_language`.

## Store page (OMN-01, `/store/?s=`)
- `StorePageService`: `GET|PUT /api/v1/branches/{id}/store-page` (`tenancy.branch.view|manage`, If-Match, 0 = never saved) and the public `GET /api/v1/public/stores/{slug}`, which answers 404 until the page is published. Slugs are unique across all businesses.
- Hours are Indian wall-clock spells per weekday (`domain/OpeningHours`): closing before opening = after midnight, the same time = 24 hours.
- The page sells nothing and stores no order: the customer sends a WhatsApp message (R-22, online sale of medicines). Codes: `TENANCY_STORE_NOT_FOUND`, `TENANCY_STORE_ADDRESS_TAKEN`, `TENANCY_STORE_INVALID`.
