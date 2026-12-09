# Module `compliance` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P4 · **Features:** CMP-01…07

## Purpose
Prescriptions, doctors, Schedule H/H1/X registers, licence checks, banned-drug guard.

## Owns tables
doctor, compliance_banned_drug (built). Planned: prescription, schedule_register_entry

## Public API (`compliance.api`)
ComplianceGuard.checkSale(lines, rx)

## Events published
—

## Allowed dependencies
Today: audit::api, catalog::api (`CatalogFacade.findItem`, to check a linked medicine), tenancy::api (package-info.java). Planned as features arrive: catalog::api, files::api, party::api

## Error codes
Built: COMPLIANCE_DOCTOR_NOT_FOUND, COMPLIANCE_DOCTOR_REGISTRATION_TAKEN, COMPLIANCE_DOCTOR_REGISTRATION_INCOMPLETE, COMPLIANCE_DOCTOR_ADDRESS_INCOMPLETE, COMPLIANCE_STATE_UNKNOWN, COMPLIANCE_SEARCH_TOO_SHORT, and for the banned list COMPLIANCE_BANNED_NOT_FOUND (404), _DUPLICATE (409), _ITEM_NOT_FOUND (404), _BATCH_ONLY_FOR_RECALL (422), _NOTIFIED_DATE_INVALID (422), _ALREADY_LIFTED (409), _LIFT_DATE_INVALID (422), _SEARCH_TOO_SHORT (400), _KIND_INVALID / _STATUS_INVALID / _DATE_RANGE_INVALID (400). Planned: COMPLIANCE_RX_REQUIRED, COMPLIANCE_ITEM_BANNED, COMPLIANCE_LICENCE_EXPIRED

## Module rules
1. All rules come from docs/compliance/COMPLIANCE.md confirmed items only.
2. Register entries are immutable.
3. Doctor master (`/api/v1/doctors`, `DoctorService`): builder's rules until Prakalya confirms: only the name is required; registration no. + state council together or neither (not forced for Schedule H1 yet); unique together ignoring case and spaces; an address needs line 1, PIN, state, city; phone is a 10-digit mobile; doctors are made inactive, never deleted; no commission fields (R-26).

4. **Banned and recalled drugs** (`/api/v1/compliance/banned-drugs`, CAT-12 + CMP-06, page `/compliance/banned-drugs`, Hub BE #1242 / FE #1243). `BannedDrugController` -> `BannedDrugService` -> `BannedDrugStore` (JDBC); pure rules in `domain/BannedDrugRules`; limits in `BannedDrugProperties` = `meno.compliance.banned.min-search-length` (2), `default-page-size` (25), `max-page-size` (100), env `MENO_COMPLIANCE_BANNED_*`. Permissions `compliance.banned.view` (list, options, one, check) and `compliance.banned.manage` (record, lift): OWNER and PHARMACIST only, because PAGES.md lists OW PH AU and **there is no AUDITOR role yet; auditor gets view (not manage) when the role exists**. Medicine link through `catalog::api` `CatalogFacade.findItem` (an unknown or another tenant's id is `COMPLIANCE_BANNED_ITEM_NOT_FOUND`); the list's medicine name is a read-only LEFT JOIN on `item` like other read sides. Audit entity `BANNED_DRUG` (activity area "Compliance", which now also holds DOCTOR).
   - **Nothing is shipped.** The list starts empty. MENO never supplies or updates statutory banned-drug entries (root AGENTS.md rule 15; same stance as the drug-schedule and GST rate masters): the pharmacy's pharmacist records them from official CDSCO / gazette notices. The page says so.
   - **Not enforced.** POS billing does not exist and purchase posting must not change money flows on an unconfirmed rule, so nothing blocks a sale or purchase. `GET …/check?itemId=&batchNo=` is the seam billing and purchase will call: it returns the ACTIVE entries that match (`item_id = itemId` and (`batch_no` is null or equals the batch, case ignored; without `batchNo` only whole-medicine entries match)), `blocked` = any match, and `mode` is fixed to `"ADVISORY"`. Entries without a linked medicine are records only and never match a check.
   - **Rules chosen by the builder, Prakalya to confirm (R-28 in `docs/compliance/RESEARCHED_ANSWERS.md`, `RULES_TO_CONFIRM.md`):** (a) who maintains the list: the tenant's pharmacist, there is no central list or import; (b) block vs warn: undecided, so the check is advisory only; once confirmed, billing / purchase decide whether `blocked` refuses the line; (c) matching: by linked medicine, plus an exact batch (case-insensitive) for a recall, a ban covers every batch; matching by composition / FDC components or by name is not built; (d) an entry has a kind (BANNED | RECALLED), a title, an optional medicine, an optional batch (recall only), a notice / gazette number (required), a notice date (required, not in the future, Asia/Kolkata day), an optional source and reason; (e) entries are never edited or deleted; a wrong one is lifted with a date (not before the notice date, not in the future) and a note (3 to 200 characters) and entered again; lifting is once, `COMPLIANCE_BANNED_ALREADY_LIFTED` after; (f) the same notice (kind, title, batch, notice no., ignoring case) can't be ACTIVE twice, but a lifted one can be entered again; (g) `Idempotency-Key` on record: a replay returns the first entry (200, `Idempotent-Replayed: true`), the same key with a different notice is `COMMON_IDEMPOTENCY_MISMATCH`; (h) list default is ACTIVE, `status=ALL` adds lifted ones, newest notice first, `summary` counts the whole list; (i) a discontinued or inactive medicine can still be linked (a recalled medicine may be off sale).
   - Answers: list `{ items: [BannedDrug], page, size, totalItems, totalPages, summary: { activeBanned, activeRecalled, lifted } }`; `BannedDrug = { id, kind, title, itemId, itemName, batchNo, referenceNo, notifiedOn, sourceNote, reason, status, liftedOn, liftedNote, createdAt, updatedAt, version }`; options `{ kinds, statuses, limits, mode }`; check `{ itemId, batchNo, blocked, mode, matches: [BannedDrug] }`.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
