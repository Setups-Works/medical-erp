# Module `taxation` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P3, P5–P6 · **Features:** GST-01…08

## Purpose
GST calculation, HSN rates, e-invoice/e-way bill via GSP, GSTR exports.

## Request flow (31-12-2026)
All 40 endpoints use the DTO, mapper and JPA flow (`docs/api/ENDPOINT_CHANGES.md`); `RequestFlowTest.MOVED` holds the nine
controllers to it. The permission is `@RequiresPermission` on the controller, so services check none (`TransferInvoiceService`
only asks whether to offer cancelling).
- The GST return, register and HSN summary figures come from posted documents of sales, purchase and inventory: native, read-only
  queries in `GstReturnRepository` and `HsnSummaryRepository`. `GstReturnReader` hands them on as `domain.Outward` / `Inward`.
- `gst_itc_block`, `gst_ims_action` and `gst_filing_status` are written with one `insert ... on conflict` in their repositories,
  so two people answering at once don't clash. Null is passed as empty text there.
- Only the end date of a `TaxRate` or `HsnTax` can change: every other column is `updatable = false`, and a trigger repeats it.
- `PracticeTaxSeeder` still uses JDBC, like the other modules' practice seeders.

## Owns tables
tax_rate, hsn_tax, hsn_rate_change, hsn_rate_change_line (built); einvoice_request, gstr_export (planned)

## Public API (`taxation.api`)
EInvoiceService (planned). The pure GST maths (`GstCalculator`, `PlaceOfSupply`) is in `common.gst`, not here: `subscription` needs it for license invoices, and a dependency on this module would close a cycle (tenancy → subscription → taxation → catalog → imports → tenancy).

## Events published
—

## Allowed dependencies
audit::api (every write is recorded), tenancy::api (`CompanyDirectory`: the GST registrations list)

## Cess and place of supply (GST-01, Hub #1298 / #1299, 15-12-2026)
- `common.gst` `GstCalculator.lineWithCess` / `invoiceWithCess` (cess on the taxable value, never split; with cess 0 identical to `line`) and `PlaceOfSupply.determine(branchState, gstin, stateCode)` (GSTIN state, else state on record, else the branch's). TypeScript twins in `packages/billing-engine` (`calcLineWithCess`, `placeOfSupply`). Vectors `gst/cess.json` (8) and `gst/place-of-supply.json` (6), written first by `scripts/vectors/generate_cess_vectors.py`; both engines pass all 86. Rules R-54 / R-55 (⚠ CA).
- Not wired into a screen: there is no POS billing yet. Purchase entry still decides intra / inter-state itself and refuses a medicine whose rate carries cess.

## Error codes
TAX_RATE_NOT_FOUND (404 for a path id, also another tenant's; 400 with `field: taxRateId` when an HSN rate names an unknown rate), TAX_HSN_RATE_NOT_FOUND (404), TAX_PERCENT_INVALID / TAX_HSN_INVALID / TAX_PERIOD_INVALID (400, with `field`; normally caught earlier as COMMON_VALIDATION_FAILED), TAX_RATE_DUPLICATE / TAX_RATE_OVERLAP / TAX_HSN_OVERLAP / TAX_RATE_PERIOD_MISMATCH (409); GST rate changes: TAX_CHANGE_HSN_DUPLICATE, TAX_CHANGE_HSN_COUNT, TAX_CHANGE_DATE_PAST (400, `field`), TAX_CHANGE_NOT_APPLICABLE (409, property `hsns`), TAX_CHANGE_NOT_FOUND (404); HSN summary: TAX_HSN_SUMMARY_RANGE_INVALID, TAX_HSN_SUMMARY_WINDOW_TOO_LONG (400, `field`), TAX_HSN_SUMMARY_COMPANY_NOT_FOUND, TAX_HSN_SUMMARY_BRANCH_NOT_FOUND (404, also another tenant's); TAX_EINVOICE_FAILED (planned)

## Module rules
1. Must pass contracts/test-vectors/gst.
2. Calculator is pure (no DB) — rates passed in.
3. GSP adapter in integrations/gst behind an interface; sandbox in staging.

## Fetch GST for an HSN (GST-09, 24-12-2026)
- `GET /api/v1/hsn-rates/lookup?hsn=` (`taxation.settings.manage` or `catalog.item.manage`): `hsn_gst_reference` rows of the longest listed heading, plus the business's own rate for the exact code. Read only; R-78.
- The web `HsnFetch` is the one **Get GST** button (pattern: DESIGN_LANGUAGE.md, look-up fields). On add / edit medicine it sits in the HSN field and saves the tax rate and HSN rate; on Add HSN rate it sits in the Tax rate field, creates and selects the tax rate and leaves the HSN rate to Save. Both use `POST /tax-rates` and `POST /hsn-rates`, so overlap rules, approval and audit apply.

## Built so far (P2, GST configuration, Hub BE #1068, 02-12-2026)
**Status: the business rules of this page are NOT confirmed by the BA / CA. The developer chose to proceed. Every rule below
marked "mine" is this task's own choice; Prakalya to confirm (open questions go on Hub task #1068).**

- `V202612021100__taxation_gst_configuration.sql`: `tax_rate` and `hsn_tax` (shape in DATA_MODEL.md), RLS, tenant-leading indexes,
  audit columns, version, composite FK `hsn_tax -> tax_rate (id, tenant_id)`, CHECKs for percentage range / 2 decimals, HSN digits and
  `valid_to >= valid_from`, immutability triggers, permission `taxation.settings.manage` ("Set up GST rates and HSN rates") for OWNER
  and ACCOUNTANT (the page's roles OW AC). Reading needs it too.
- **No statutory value is shipped or hard-coded** (root AGENTS.md §9, RESEARCHED_ANSWERS R-01 is "CA to confirm"): the rate master and
  the HSN mapping start EMPTY and the accountant records what applies (same stance as the drug-schedule rules page in catalog).
  Tests use arbitrary placeholder numbers.
- Endpoints (`TaxRateController`, `HsnRateController`, `GstRegistrationController`; services `TaxRateService`, `HsnRateService`,
  `GstRegistrationService`; repositories `TaxRateRepository`, `HsnTaxRepository`; pure shape rules in `domain/TaxRules`):
  - `GET /api/v1/gst/registrations` -> `{ items: [{ id, legalName, tradeName, gstin, registrationType, registrationTypeLabel, stateCode,
    stateName, pan, primary }] }`. Read-only list of the tenant's companies through `tenancy.api.CompanyDirectory` (primary first). Editing
    stays in onboarding / company admin. Composition shows only as the registration type.
  - `GET /api/v1/tax-rates?active&page&size` (page envelope, newest start first; `active=true` = valid today by the injected Clock,
    `false` = ended or not started) -> items `{ id, rate, cess, validFrom, validTo, inUse, updatedAt, version }`; `inUse` = number of HSN
    mappings using the rate (any period). `POST /api/v1/tax-rates` `{ rate, cess?, validFrom, validTo? }` (201 + ETag). `PUT
    /api/v1/tax-rates/{id}` `{ validTo }` (If-Match = version).
  - `GET /api/v1/hsn-rates?q&taxRateId&active&page&size` (q = 2 to 8 digits matched anywhere in the HSN, those starting with it first)
    -> items `{ id, hsn, taxRateId, rate, cess, validFrom, validTo, updatedAt, version }`. `POST /api/v1/hsn-rates` `{ hsn, taxRateId,
    validFrom, validTo? }` (201 + ETag). `PUT /api/v1/hsn-rates/{id}` `{ validTo }` (If-Match).
  - `rate` and `cess` are JSON strings with 2 decimals ("7.50"; API_GUIDELINES: no floats). Audit entities TAX_RATE and HSN_TAX with
    before / after; an unchanged save writes no version and no audit entry.
- Rules (mine, Prakalya to confirm):
  1. A percentage is 0 to 100 with at most 2 decimals (VALIDATION_AND_BUSINESS_RULES.md §4); an omitted cess is 0. Stored as numeric(7,4).
  2. A saved rate or HSN mapping is never edited: only `valid_to` can change (database trigger as well). To change a rate, end the
     old row and add a new one. No delete. The end date is required on the PUT (it can't be cleared again).
  3. The end date may equal the start date (a one-day row), never precede it (400 TAX_PERIOD_INVALID).
  4. Two rows with the same rate + cess must not share a day (409 TAX_RATE_OVERLAP); the same rate + cess + start date is 409
     TAX_RATE_DUPLICATE. A different cess makes a different rate. Checked by the service (an exclusion constraint needs the
     `btree_gist` extension, which no migration / Azure config here enables) plus the unique index.
  5. HSN is 4, 6 or 8 digits, free text digits (there is no HSN master table; no check that the HSN exists in the GST schedule).
  6. One HSN has at most one mapping on any day (409 TAX_HSN_OVERLAP, also for the same start date). The mapping's rate must be the
     tenant's own (400 TAX_RATE_NOT_FOUND with `field: taxRateId`, also for another tenant's rate) and the mapping's start date must lie
     inside the rate's own period (409 TAX_RATE_PERIOD_MISMATCH). The mapping's end date is not tied to the rate's end date.
  7. A rate's end date can't be set before the start of an HSN mapping that uses it (409 TAX_RATE_PERIOD_MISMATCH).
  8. Reading and writing both need `taxation.settings.manage`; another tenant's id is 404, never 403.
- **Not built:** any seeded rate or HSN row (the accountant enters them); composition interest / late fee (the CMP-08 / GSTR-4 figures are built: `CompositionReturnService`, rate and due dates in `composition_return_rule`); an HSN master table / lookup;
  import of the rates from a notification; a "rate for this HSN on this date" lookup for other modules
  (add `taxation.api` when the first consumer needs it); an item's HSN is not validated against `hsn_tax` yet (VALIDATION §4 says it
  should be once rates exist).

## GST calculator (Hub #377)
`common/gst/GstCalculator` (pure static, BigDecimal, no Spring): `line` and `invoice`, CALCULATIONS.md sections 2-4, twin of `calcLine` / `calcInvoice`. Rates, the CGST/SGST odd-paisa head and grand-total rounding are parameters. Passes `gst/`, `pricing/exclusive.json` and `schemes/free-and-scheme.json` via `TestVectorsTest`. Other engine functions: `docs/architecture/BACKEND_IMPLEMENTATION.md` section 4.

## Implements `catalog.api.TaxRateDirectory` (Add medicine, Hub BE #1176)
`service/TaxRateDirectoryService` (read only) answers catalog's questions "which GST does this HSN carry on this date", "this rate id" and "rates in force" from `HsnTaxRepository` / `TaxRateRepository`. catalog depends on its own interface, not on taxation (taxation already depends on `catalog::api`), so the module graph stays acyclic.

## Built: GST rate changes (P3, GST-15, Hub BE #1128, 05-12-2026)
**R-50 ("rolling out a GST rate change") is "CA to confirm". The developer chose to build the mechanics now; questions
for Prakalya are on Hub #1128.** Builder's rules, in `domain/RateChangeRules` and V202612051000:

- `V202612051000__taxation_hsn_rate_change.sql`: `hsn_rate_change` + `hsn_rate_change_line` (shape in DATA_MODEL.md), RLS, frozen by
  trigger (no update, no delete), CHECKs on counts, notes, rate shape and the old-rate triple.
- `RateChangeController` → `/api/v1/gst/rate-changes`: `GET` (history, newest change date first, `hsn` = 2 to 8 digits found in a
  line's HSN, paging), `GET /{id}` (the change with its lines and totals), `POST /preview` (saves nothing), `POST` (apply, 201).
  Body `{ hsns[1..200], taxRateId, effectiveFrom, notes? }`. `RateChangeService` (permission `taxation.settings.manage`, audit
  `GST_RATE_CHANGE` + `HSN_TAX` per row ended / added), `RateChangeRepository` (`pg_advisory_xact_lock` per tenant + HSN, taken in
  sorted order).
- Rules (mine, to confirm): the change date is today (Asia/Kolkata) or later; each HSN once; the new rate is one of the tenant's
  own and valid on that date (409 TAX_RATE_PERIOD_MISMATCH). Per HSN: CHANGE (its row in force ends the day before), NEW (no row
  that day), SAME (already this rate + cess), LATER_RATE (a row starts on or after the date, including on it). Only CHANGE and NEW
  apply; anything else refuses the whole change (409 TAX_CHANGE_NOT_APPLICABLE, nothing saved). A replay therefore finds SAME /
  LATER_RATE and is refused (no idempotency key needed: no money or stock moves).
- Impact (a report, read-only SQL on catalog / inventory / purchase tables, like the stock pages read item names): active
  medicines whose `item.hsn_code` begins with the HSN; batches with stock on hand, quantity and value at landed cost else purchase
  rate; distinct DRAFT / ISSUED purchase orders with such a medicine. Preview totals count a medicine once across HSNs; a saved
  change's totals add up its lines.
- **Not built:** re-pricing drafts and open orders on the change date; MRP relabel prompts (the report counts batches in stock
  "to check labels"); cancelling a change before its date (apply a later change instead); back-dated changes.

## Invoice validation (/gst/validation, GST-11)

- Read-only, so no table, migration or audit entry. `InvoiceValidationService` + `InvoiceValidationController`
  (`/api/v1/gst/validation`), permission `taxation.settings.manage`; another tenant's invoice id is 404
  `TAX_VALIDATION_INVOICE_NOT_FOUND`.
  - `GET /invoices?from&to&status&branchId&outcome&page&size`: purchase invoices dated from..to (both required, at most 366 days,
    at most 2000 invoices: `TAX_VALIDATION_RANGE_INVALID`, `TAX_VALIDATION_TOO_MANY`); `status` DRAFT / POSTED / REVERSED (none =
    draft + posted, `TAX_VALIDATION_STATUS_INVALID`); `outcome` ERRORS / WARNINGS (warnings only) / CLEAN
    (`TAX_VALIDATION_OUTCOME_INVALID`). Problems first, then newest; `summary` covers every invoice in the range.
  - `GET /invoices/{id}`: one invoice's check plus each line with the rate the HSN masters give (`expectedRate`, `rateHsn`).
  - `GET /masters`: active medicines without HSN (first 100 + count), HSN codes in use with no rate today, active parties whose
    GSTIN fails the check character or disagrees with their state.
  - Money is decimal text at 4 dp, percentages text at 2 dp.
- Reads other modules only through their `api`: `purchase.api.PurchaseGstFacts`, `catalog.api.CatalogFacade.hsnInUse /
  itemsWithoutHsn`, `party.api.PartyGstinFacts` (package-info allows them; none of them depends on taxation).
- The checks are `domain/InvoiceGstCheck` (pure). Issue codes: SUPPLIER_GSTIN_INVALID, SUPPLIER_STATE_MISMATCH,
  SUPPLIER_STATE_MISSING, UNREGISTERED_SUPPLIER_TAX (warning), NO_LINES (warning), WRONG_TAX_TYPE, CGST_SGST_SPLIT, HSN_MISSING,
  HSN_NO_RATE, RATE_MISMATCH, TAX_AMOUNT, LINE_TOTAL, HEADER_TOTALS, ROUND_OFF_LIMIT, GRAND_TOTAL; masters: GSTIN_INVALID,
  STATE_MISSING, STATE_MISMATCH.
- Sources: VALIDATION_AND_BUSINESS_RULES.md §5 (GST row), CALCULATIONS.md §3 (tax per line at 2 dp, round-off within 0.50) and §4
  (same state as the place of supply = CGST + SGST, else IGST). The place of supply is the branch's state; the supplier's state is
  its GSTIN's first two digits, else the party's state. The rate applies on the supplier's invoice date.
- Builder's choices, on Hub #1142 for Prakalya to confirm: 0.01 rupee tolerance on line tax, the CGST / SGST split and totals (the
  odd-paisa rule is still VERIFY); an HSN is covered by a rate row for the same code or its first 6 or 4 digits, longest wins; an
  unregistered supplier charging GST is a warning; grand total = taxable + taxes + cess + round-off. Not checked: the 4 / 6 digit HSN
  turnover rule (open CA question), cess per line (lines have none), reverse charge and composition suppliers, sales invoices (no
  sales module yet), e-invoice fields.

## HSN summary (/gst/hsn-summary, GST-02, P4, Hub BE #1240)

**A read-only report that PREPARES a summary for review. It does not file or claim filing (root rule 15).** The rules below are
the builder's own (Prakalya / CA to confirm; RESEARCHED_ANSWERS R-04 on 4 / 6 digit HSN is "CA to confirm").

- `V202612091000__taxation_report_view_permission.sql`: permission `taxation.report.view` ("See GST reports") for OWNER and
  ACCOUNTANT (PAGES roles OW AC). No schema change, no audit entry (nothing is written).
- `HsnSummaryController` -> `GET /api/v1/gst/hsn-summary?from&to&companyId&branchId` (from / to required ISO dates) and
  `GET /api/v1/gst/hsn-summary/options` -> `{ maxDays, companies:[{ id, name, gstin, primary }], branches:[{ id, companyId, name,
  code, headOffice }] }` (companies through `tenancy.api.CompanyDirectory`, branches by a native query because the directory has no company).
  Not paged: the window is capped by `meno.taxation.hsn-summary.max-days` (default 366, `HsnSummaryProperties`) and a row is one
  HSN + unit + rate. Response `{ from, to, companyId, branchId, items:[{ hsn, missing, description, itemCount, unitCode, unitLabel,
  rate, lineCount, totalQty, totalValue, taxable, cgst, sgst, igst, cess }], totals:{ totalValue, taxable, cgst, sgst, igst, cess,
  totalTax, invoiceCount, lineCount, missingHsnLines } }`. Money and quantities are 4 dp decimal strings, `rate` text (2 dp).
- `HsnSummaryService` (permission `taxation.report.view`), `HsnSummaryRepository` (native, read-only SQL over `sales_invoice`, `sales_line`,
  `item`, `unit`, `branch`, `company`: there is **no facade for these yet**, like the other report read-sides), `domain/HsnSummaryRules`
  (pure grouping with `BigDecimal`, unit-tested).
- Rules (mine):
  1. Only `status = 'POSTED'` invoices dated from..to (`doc_date`, both ends included); DRAFT and CANCELLED are left out.
  2. A row is one (HSN, unit, GST rate). HSN is the medicine's CURRENT `item.hsn_code` as stored (`sales_line` keeps no HSN snapshot
     yet), shown with all its digits: no 4 / 6 digit truncation until the turnover-band setting exists. The unit is the medicine's
     pack unit (`item.pack_unit_id`; none = null `unitCode`), the rate is the line's `gst_rate`.
  3. Lines whose medicine has no HSN form one row per unit + rate with `hsn: null`, `missing: true` so they can be fixed; they are
     counted in `totals.missingHsnLines` and sort last.
  4. `totalQty` = qty + free_qty. `totalValue` = sum of `line_total`. `taxable`, `cgst`, `sgst`, `igst` are sums of the line columns.
     `cess` is always 0: `sales_line` has no cess column. `totalTax` = cgst + sgst + igst. Quantities across units are not added.
  5. `description`: the medicine's name when the row holds one medicine, else "N medicines".
  6. Rows are sorted by HSN, then rate, then unit; the no-HSN rows last.
  7. Not netted / not included: credit notes and sales returns (not built), inward (purchase) HSN, a B2B / B2C split, nil-rated /
     exempt / non-GST separation.
  8. `from` after `to` = 400 TAX_HSN_SUMMARY_RANGE_INVALID; more days than the window = 400 TAX_HSN_SUMMARY_WINDOW_TOO_LONG; an unknown
     company or branch (or another tenant's, or a branch not in the chosen company) = 404, never 403.
- Nothing creates a sales invoice yet (billing is not built), so real tenants get an empty report; tests insert rows.
- **Not built:** truncation to 4 / 6 digits by turnover band, a per-line HSN snapshot, credit-note / return netting, inward HSN
  summary, export (CSV / JSON) for GSTR-1, a branch filter limited to the person's own branches (the report is tenant-wide for the
  two roles), HSN description from a master.

Also follow `backend/marunthagam-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
- `/api/v1/gst/returns/*` (ACX-09, RPT-08, GST-03/04/05/10): summary, GSTR-1, GSTR-3B, ITC register, 2B reconciliation from posted documents. Prepare and export only. B2CL limit `meno.gst.b2cl-threshold`, matching tolerance `meno.gst.2b-tolerance`.
- GST-12 `/api/v1/gst/rcm` (self-invoices; `taxation.api.RcmPosted` makes accounting book Dr input, Cr output), GST-13 `/gst/gstr9`, GST-14 `/gst/ims` (records actions on imported 2B invoices; nothing is sent to GSTN).
- GST-09 presets: `GET /api/v1/tax-rates/presets` reads `tax_rate_preset` (reference data, changed by migration). They fill the add form; a tenant's rates are only what it saves.

## Tax invoice of a transfer between two GSTINs (INV-08, V202612313300)
- `GET|POST /api/v1/stock-transfers/{id}/tax-invoice` and `POST …/cancel` (`TransferInvoiceService`). inventory.transfer.view to read; .manage at the sending branch to make or cancel. Tables `transfer_invoice`, `transfer_invoice_line`; document type `TTI`, its own series; one live invoice per transfer, and asking again returns it.
- Value = quantity x the batch's purchase rate (Rule 28: accepted where the receiver takes full credit). So a composition or unregistered receiver is refused (raise a sales invoice), and so is a sender that can't charge GST. Rate = the HSN's rate today; IGST across state codes, else CGST and SGST halves (`TransferTax`). A missing HSN, a missing rate or cess is refused with the medicine's name.
- Cancel only while the goods are in transit and in the invoice's own month; afterwards they go back on a new transfer.
- Returns: GSTR-1 B2B, HSN summary and document series of the sender; input tax credit of the receiver only once the transfer is RECEIVED (s.16(2)(b)), in the month of the later of the two dates.
- `TransferInvoicePosted` makes the books entries (accounting). Not built: cess on a transfer, e-invoice and e-way bill for it.
