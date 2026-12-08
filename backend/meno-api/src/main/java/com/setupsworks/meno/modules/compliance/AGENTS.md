# Module `compliance` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P4 · **Features:** CMP-01…07, CMP-12

## Purpose
Prescriptions, doctors, Schedule H/H1/X registers, licence checks, banned-drug guard.

## Owns tables
doctor (built), compliance_ceiling_price (built). Planned: prescription, schedule_register_entry

## Public API (`compliance.api`)
ComplianceGuard.checkSale(lines, rx)

## Events published
—

## Allowed dependencies
Today: audit::api, catalog::api (medicine exists), tenancy::api (package-info.java). The MRP check also reads item, batch, stock_balance, branch, hsn_tax and tax_rate by JDBC, read-only (see rule 4). Planned as features arrive: catalog::api, files::api, party::api

## Error codes
Built: COMPLIANCE_DOCTOR_NOT_FOUND, COMPLIANCE_DOCTOR_REGISTRATION_TAKEN, COMPLIANCE_DOCTOR_REGISTRATION_INCOMPLETE, COMPLIANCE_DOCTOR_ADDRESS_INCOMPLETE, COMPLIANCE_STATE_UNKNOWN, COMPLIANCE_SEARCH_TOO_SHORT; ceiling prices: COMPLIANCE_CEILING_NOT_FOUND (404), _ITEM_NOT_FOUND (404), _OVERLAP (409), _ALREADY_ENDED (409), _END_DATE_INVALID (422), _DATE_INVALID (422), _PRICE_INVALID (422), _SEARCH_TOO_SHORT (400), plus COMMON_IDEMPOTENCY_MISMATCH. Planned: COMPLIANCE_RX_REQUIRED, COMPLIANCE_ITEM_BANNED, COMPLIANCE_LICENCE_EXPIRED

## Module rules
1. All rules come from docs/compliance/COMPLIANCE.md confirmed items only.
2. Register entries are immutable.
3. Doctor master (`/api/v1/doctors`, `DoctorService`): builder's rules until Prakalya confirms: only the name is required; registration no. + state council together or neither (not forced for Schedule H1 yet); unique together ignoring case and spaces; an address needs line 1, PIN, state, city; phone is a 10-digit mobile; doctors are made inactive, never deleted; no commission fields (R-26).

4. **NPPA / DPCO ceiling prices** (`/api/v1/compliance/ceiling-prices`, `CeilingPriceService`, CMP-12, page `/compliance/ceiling-prices`, permissions `compliance.ceiling.view` / `.manage` for OWNER and PHARMACIST). **RULES NOT CONFIRMED** (R-21 in RESEARCHED_ANSWERS.md, RULES_TO_CONFIRM.md, CALCULATIONS.md section 19). The developer told us to build anyway; every point below is the builder's choice, **Prakalya to confirm**:
   - *Source:* MENO ships NO ceiling price and does not update them (statutory honesty, root AGENTS.md rule 15). The table starts empty; the pharmacy types each entry in from an NPPA notification (notification number and date required). The page says so.
   - *Unit:* the ceiling is per the medicine's **pack, excluding GST**, in the unit of `batch.mrp`. Not per tablet / ml (that needs the pack size and a confirmed rule).
   - *GST treatment:* batch MRP includes GST, so `mrp_ex_gst = mrp / (1 + rate / 100)` in BigDecimal at 4 dp HALF_UP (`CeilingRules.check`), compared with the ceiling at 4 dp; OVER when above, else WITHIN. The rate is the `tax_rate.rate` of the medicine's `item.hsn_code` mapping in `hsn_tax` valid today (read-join by JDBC, taxation has no api for it yet). No HSN or no mapping today = **NO_RATE**: never guess a rate, never fall back to the medicine's own rate. Cess is not taken out.
   - *Warn vs block:* **advisory only** (`mode = ADVISORY`). NOT wired: warn at purchase (purchase posting must not change on an unconfirmed rule) and block at sale (billing not built). `GET /check?itemId=&date=` returns the effective entry or none, ready for purchase / billing to call later.
   - *Periods:* one medicine has at most one entry on any day (service check + trigger under an advisory lock; no btree_gist). An entry is created open-ended; a new notification = end the old entry (the last day it applies) and add a new one starting the day after. A saved entry can only be ended (`POST /{id}/end`, If-Match), once; never edited, never deleted (DB triggers back this).
   - *Limits* are configuration `meno.compliance.ceiling.*`: `max-price` (10000000), `earliest-date` (2000-01-01), `max-future-days` (366), `search-min-chars` (2); the form reads them from `/options`. "Today" is the server clock's date, like the HSN rates.
   - *MRP check report* (`GET /mrp-check`): batches with a stock balance above zero of medicines whose entry is in force today, optional `branchId` and `status` (OVER / WITHIN / NO_RATE); filtered and paged in memory (only medicines with a ceiling are read); the summary counts the branch filter before the status filter. Audit entity `CEILING_PRICE` (activity area Compliance). Idempotency-Key on create: same key and same values replays (200), other values 422.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
