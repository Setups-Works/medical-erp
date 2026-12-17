# Module `party` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P2 · **Features:** PTY-01…10

## Built so far (26-11-2026)
- GSTIN fetch (PTY-15, `docs/product/GSTIN_FETCH.md`): `GET /api/v1/gstin-verifications/{gstin}`, `GstinVerificationService` (§4 checks first via `common/gst/Gstin`, 24 h cache, per-tenant limit, log line as audit until the audit module) → `integrations.api.GstinVerifier`. Permission `party.supplier.create` or `party.customer.create` or `tenancy.onboarding.manage`. Allowed deps now `integrations::api`, `tenancy::api`.
- Codes: PARTY_GSTIN_INVALID (422, `failedCheck` FORMAT/STATE/PAN/CHECK_CHARACTER), PARTY_GSTIN_NOT_FOUND (404), PARTY_GSTIN_RATE_LIMITED (429), PARTY_GSTIN_SERVICE_UNAVAILABLE (503).

## Built so far (P2, Supplier list, Hub BE #1062, 01-12-2026)
- Supplier list (PTY-01): `GET /api/v1/suppliers?q&active&page&size` (`SupplierController`, `SupplierListService`, `SupplierQueries` JDBC). Permission `party.supplier.view` (OWNER, BRANCH_MANAGER, INVENTORY_MANAGER, ACCOUNTANT; BILLING_OPERATOR and PHARMACIST do not have it). Page envelope `items, page, size, totalItems, totalPages` (default size 25, max 200); `q` 2+ characters over name, code, GSTIN, phone (names starting with q first), `active` omitted = all; sorted by name. Only `party_type = 'SUPPLIER'`.
- Owns tables now: `party` (V202612012200, minimal core; see DATA_MODEL.md). **Nothing creates suppliers yet** (Add supplier page, P6); `party_contact`, `party_address`, `party_licence`, `party_bank_account`, credit terms do not exist, so the drug-licence status column, bank and contacts are not built.
- New code: PARTY_SEARCH_TOO_SHORT (400).
- Rules I set myself (Kamesh / Prakalya to confirm): list shows active and inactive suppliers unless `active` is sent; q minimum 2 characters (as the Medicine list); one supplier name per tenant and type (ignoring case and spacing), one GSTIN per tenant and type, one code per tenant across types; a customer may share a supplier's name or GSTIN (a firm can be both).

## Built so far (P2, Supplier details, Hub BE #1064, 02-12-2026)
- Supplier details (PTY-01): `GET /api/v1/suppliers/{id}` (`SupplierController`, `SupplierDetailService`, `SupplierQueries.findById`), permission `party.supplier.view`. Returns `SupplierDetail`: id, code, name, printName, gstin, stateCode, stateName, phone, creditDays, active, createdAt, updatedAt, version (party type is not exposed). `ETag` = version. `stateName` comes from `tenancy.api.TenantFacade.stateName(code)` (added; finds a state even if it is no longer in force, so a saved supplier keeps its state name).
- New code: PARTY_SUPPLIER_NOT_FOUND (404): unknown id, a customer / doctor / retailer id, and another tenant's supplier all answer it. A non-UUID id is 400.
- No schema change, no new permission. Read-only.
- NOT built, and why: edit / write endpoints (the Add supplier page, P6, owns creating and changing suppliers); contacts, addresses, drug / food licences, bank accounts, TDS, credit limit and opening balance (their tables do not exist yet); audit history (nothing writes to `party` yet, so there is nothing to show); PAN or other GSTIN-derived fields (no confirmed rule); outstanding balance and purchase history (accounting / purchase modules).
## Built so far (P2, Customer list, Hub BE #1066, 02-12-2026)
- Customer list (PTY-02 / PTY-03): `GET /api/v1/customers?q&type&active&page&size` (`CustomerController`, `CustomerListService`, `CustomerQueries` JDBC), same envelope, search and ordering as the supplier list. Permission `party.customer.view` (V202612012300: OWNER, BRANCH_MANAGER, PHARMACIST, BILLING_OPERATOR, ACCOUNTANT; the inventory manager does not have it). Shows `CUSTOMER` and `RETAILER` rows together; `type` (CUSTOMER or RETAILER, any case) narrows it, anything else is PARTY_TYPE_INVALID (400). Suppliers and doctors never show.
- **Gaps against the feature rows:** the retail customer's address, age / gender, allergies note and the retailer's DL numbers + expiry, credit limit, price list, route and salesman need columns / tables that do not exist yet (`party_address`, `party_licence`, credit terms, patient fields); they come with Add customer (P6) and Customer details (P2). The list shows what `party` holds today. Nothing creates customers yet.
- Wholesale manager (WM) has no seeded role, so the permission is not granted to it; a tenant can grant `party.customer.view` to a custom role.
- New code: PARTY_TYPE_INVALID (400).

## Built so far (P2, Customer details, Hub BE #1072, 02-12-2026)
- Customer details (PTY-02): `GET /api/v1/customers/{id}` (`CustomerController`, `CustomerDetailService`, `CustomerQueries.findById`), permission `party.customer.view`. Returns `CustomerDetail`: id, type (CUSTOMER or RETAILER), code, name, printName, gstin, stateCode, stateName, phone, creditDays, active, createdAt, updatedAt, version. `ETag` = version; `stateName` from `TenantFacade.stateName`.
- New code: PARTY_CUSTOMER_NOT_FOUND (404): unknown id, a supplier / doctor id and another tenant's customer all answer it. A non-UUID id is 400.
- No schema change, no new permission. Read-only.
- NOT built (needs columns / tables that don't exist, and Prakalya's rules): address, age / gender, allergies note (patient details, handle with care), retailer DL numbers and expiry, credit limit, price list, route, salesman, sales history and outstanding, audit history, edit. They come with Add customer (P6).

## Purpose
Suppliers, customers, retailers, doctors; GST/DL details; credit terms; opening balances.

## Owns tables
party, party_contact, party_address, credit_terms

## Public API (`party.api`)
PartyFacade.find(id), creditStatus(id), snapshot(id)

## Events published
PartyChanged

## Allowed dependencies
tenancy::api

## Error codes
PARTY_INVALID_GSTIN, PARTY_DL_EXPIRED, PARTY_DUPLICATE

## Module rules
1. Validate GSTIN format + checksum + state code.
2. Credit status = limit − outstanding (from payment/accounting read model).

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.

## Built so far (P3, Supplier transactions, Hub BE #1092, 03-12-2026)
- `party.api.SupplierLookup` (read-only: `find(tenantId, id)` → id, code, name, GSTIN, active; empty for a customer, doctor, unknown or another tenant's id), implemented by `SupplierLookupService` over `SupplierQueries`; `party/api` is now a named interface. Reporting uses it for the purchase register (`/api/v1/reports/purchase/suppliers/{id}/…`); no new endpoint, table or permission in this module.
- `party.api.PartyGstinFacts.withGstin(tenantId, limit)` (read-only, GST-11): active suppliers, customers and retailers that have a GSTIN, by name, over `PartyGstinQueries`. Used by `taxation` for the Invoice validation masters check.

## Supplier import
`service/SupplierImportHandler` is the `suppliers` type of the Import centre (PLT-16); it creates suppliers through `SupplierCreateService` (audit `SUPPLIER`), the one create path the Add supplier page (P6) will share. Field rules live in `domain/SupplierFieldRules` (mirror of the `party` constraints). party depends on `imports::api` and `audit::api`.

## Customer import (P3, Hub BE #1098, 03-12-2026)
`service/CustomerImportHandler` is the `customers` type of the Import centre (PLT-16 / ADM-06, `/admin/imports?type=customers`, PAGES.md role OW); it creates customers and retailers through `CustomerCreateService` (audit `CUSTOMER`), the first and only create path for them (the Add customer page, P6, will share it). Writes go through `repository/CustomerStore` (JDBC, mirror of `SupplierStore`); field rules in `domain/CustomerFieldRules` (same patterns and messages as `SupplierFieldRules`, i.e. the `party` constraints). Permission `party.customer.create` already existed (V202611262400, OWNER only), so no migration. No schema change.
- Columns (template order): Customer name (required), Code, Print name, Type, GSTIN, State code, Phone, Credit days.
- **Rules I set myself (mine, Prakalya to confirm):**
  - Type is Customer or Retailer (any case); empty = Customer; anything else is a row error (`PARTY_TYPE_INVALID`).
  - Only the name is required. A customer without GSTIN is normal (walk-in, unregistered); a retailer without GSTIN is allowed here too (no GSTIN-required rule invented). GSTIN: shape, check character, active state, state taken from it, a mismatching State code is an error (as suppliers).
  - Duplicates follow the table's unique indexes: name per tenant and party type (case / spaces ignored), GSTIN per tenant and type, code per tenant across all party types; checked against the database and against earlier rows of the file (file keys include the type, so a Customer and a Retailer of the same name do not collide). No update mode: a duplicate row is an error (`PARTY_CUSTOMER_NAME_TAKEN`, `PARTY_CUSTOMER_GSTIN_TAKEN`, `PARTY_CODE_TAKEN`).
  - **Flag:** retail customers often share names (two "Ramesh Kumar"), and the unique name-per-type index of the party core migration makes the second one an error. This import does not change that constraint; Prakalya to decide if retail customers should be allowed to share names (it would need a new migration).
  - Customers are created Active. Credit days 0 to 9999, empty = not set.
  - Not columns (no tables / columns yet): address, contacts, drug licence numbers, credit limit, price list, route, salesman, age / gender, allergies, opening balance / outstanding.

## Add supplier / Add customer (P2, Hub BE #1178 / #1180, 07-12-2026)
- `POST /api/v1/suppliers` and `POST /api/v1/customers` (`PartyAddService`, one transaction, audit CREATE `SUPPLIER` / `CUSTOMER` with counts only), body `PartyInput.Create`: identity, `kind`, `registrationType`, GSTIN, `rateMode`, credit days / limit, `contacts[]`, `addresses[]`, `licences[]`. 201 + Location + ETag. `GET /api/v1/party-options` (`PartyOptionsService`, any create / view permission of the two) feeds the forms. Supplier and customer details now return `profile` (`PartyProfile`).
- Permissions: `party.supplier.create` (OWNER, BRANCH_MANAGER, INVENTORY_MANAGER), `party.customer.create` (OWNER, BRANCH_MANAGER, BILLING_OPERATOR). No Idempotency-Key (not money or stock; the unique name stops a repeat).
- Tables (V202612072000): `party_contact`, `party_address`, `party_licence`, `party_code_series`, `party_registration_type`; new `party` columns. See DATA_MODEL.md.
- Codes: PARTY_OPTION_INVALID, PARTY_GSTIN_REQUIRED, PARTY_GSTIN_NOT_ALLOWED, PARTY_GSTIN_INVALID (reused), PARTY_GSTIN_STATE_MISMATCH, PARTY_PRIMARY_CONTACT_REQUIRED / _DUPLICATE, PARTY_CONTACT_MOBILE_REQUIRED, PARTY_BILLING_ADDRESS_REQUIRED / _DUPLICATE, PARTY_STATE_UNKNOWN, PARTY_LICENCE_INVALID, PARTY_LICENCE_DUPLICATE (422); PARTY_SUPPLIER_NAME_TAKEN, PARTY_CUSTOMER_NAME_TAKEN, PARTY_*_GSTIN_TAKEN, PARTY_CODE_TAKEN, PARTY_DUPLICATE (409), PARTY_CODE_SERIES_MISSING (422). Field-bound errors carry a `field` property (`contacts.0.mobile`).
- **Rules I set myself (Prakalya to confirm):** a party has exactly one primary contact (with a mobile) and one billing address (its state = GSTIN state; the party's state and phone are copied from them); GSTIN need per registration type is data from the catalogue; a customer type RETAILER makes a RETAILER party, DOCTOR is not offered; licence form list (20, 21, 20B, 21B, 20C, 21C), number 3-40 chars, FSSAI 14 digits, expired licences are accepted and nothing blocks trading (PTY-04); landline format of `office_no`; one name per party type (two retail customers named alike are refused, as in the import); party code counter per tenant and type, outside `number_series`.
- NOT built: GSTIN fetch on the form (PTY-15, INT-17 backend exists), bank (PTY-20), reminders (PTY-21), PAN / TDS / MSME (PTY-22/23), dual role (PTY-25), interest (PTY-29), patient profile (PTY-30), licence scans and 30/15/7 day reminders, party group, price list / route / salesman, editing a party. PLT-22: the PIN directory (`ref_pincode`, lookup `/api/v1/reference/pincodes/{pin}`) already existed in `platform`; the address form calls it, nothing new was seeded and no PIN data was invented.
- `party.api.CustomerLookup` (added for held bills, POS-09): read-only `find(tenantId, id)` -> `CustomerRef(id, name, active)` for a customer or retailer of the tenant (not suppliers or doctors). No permission check; the caller's module does that.

## Built: customer groups and opening balances (PTY-12, PTY-10, Hub #490, 10-12-2026)
- `GET|POST /api/v1/customer-groups`, `PUT /{id}` (If-Match); `GET /api/v1/parties/{id}/terms`, `PUT .../opening-balance`, `PUT .../group` (If-Match = the party's version). V202612101300.
- Permissions `party.group.view` (OWNER, BRANCH_MANAGER, ACCOUNTANT) / `.manage` (OWNER, BRANCH_MANAGER), `party.opening.manage` (OWNER, ACCOUNTANT). Reading terms needs the supplier or customer view permission; a doctor or another tenant's id is 404 `PARTY_NOT_FOUND`.
- Codes: `PARTY_GROUP_{NAME,DISCOUNT,LIMIT,DAYS}_INVALID`, `PARTY_GROUP_NAME_TAKEN`, `PARTY_GROUP_NOT_FOUND`, `PARTY_GROUP_INACTIVE`, `PARTY_GROUP_CUSTOMERS_ONLY`, `PARTY_OPENING_AMOUNT_INVALID`, `PARTY_OPENING_SIDE_REQUIRED`.
- Rules (builder's, Prakalya to confirm): the permissions; a zero amount removes the opening balance; a switched-off group takes no new customers. Not built: group price list, applying group terms, Dr = Cr and go-live lock.

## Built: licence scans and expiry reminders (PTY-19, Hub #782, 12-12-2026)
- `PUT` / `GET /api/v1/parties/{id}/licences/{licenceId}/scan` (PDF, JPEG, PNG, 5 MB). View = party view permission, upload = party create permission.
- `LicenceReminderJob` (08:00 IST): in-app `LICENCE_EXPIRY` notice to holders of the party create permission, once per licence and reminder day (`meno.party.licence-reminder.days`, default 30/15/7). ⚠ Days not confirmed. Email / SMS not sent.

## Default discounts (PTY-27, Hub #1300 / #1301, 16-12-2026, V202612161000)
- `party.discount_pct`, `cash_discount_pct`, `special_discount_pct` (0 to 100, null = not set). `PUT /api/v1/parties/{id}/discounts` (If-Match, `party.discount.manage`: OWNER, BRANCH_MANAGER; 400 `PARTY_DISCOUNT_INVALID`); `GET .../terms` returns them with `groupDiscountPct`. Audited on the supplier or customer.
- `party.api.PartyDiscounts.of(tenantId, partyId)` is what a new sale or purchase document copies: the party's own values, and for the trade discount the customer group's when the party has none. A saved document keeps its own copy.
- **No document copies them yet:** there is no sales invoice entry, and purchase entry (PR 308) does not call this. How the three combine on a line is PRC-05 (⚠, not decided).
## GSTIN fetch on the Add pages (PTY-15, Hub #1178 / #1179, 15-12-2026, V202612151200)
- `PartyAddService` asks `GstinVerificationService` (cache 24 h, per-tenant limit) about the GSTIN **on the server** when a supplier or customer is saved, so the form cannot skip it. **Cancelled** is refused (422 `PARTY_GSTIN_CANCELLED`, field `gstin`); **Active** and **Suspended** are stored read-only on the party (`gst_status`, `gst_legal_name`, `gst_cancelled_on`, `gst_checked_at`, `gst_source`) and returned in the details `profile` (`gstStatus`, `gstLegalName`, `gstCheckedAt`). A provider that is off, down, rate limited or does not know the GSTIN never blocks a save: no status is stored.
- The form's Fetch button uses the existing `GET /api/v1/gstin-verifications/{gstin}`: it fills the name, registration type and billing address only where they are empty and shows Active / Suspended / Cancelled in words.
- Not built: warnings at purchase and sale entry (purchase entry is PR 308, sales entry does not exist: both can read `gstStatus` from the supplier / customer details), re-checking an existing party's status on a schedule (the stored status is the status at creation), the GSP provider choice and its cost (INT-17, ⚠ Nitheesh / Prakalya: `MENO_GSTIN_PROVIDER` is still `none` unless set).

## Supplier ledger (PTY-06, `/masters/suppliers/[id]/ledger`, Hub BE #1314 / FE #1315, 17-12-2026, V202612171300)
- `GET /api/v1/suppliers/{id}/ledger?from&to&branchId&asOf&page&size` answers the supplier's statement: `supplier`, `openingBalance {amount, side}`, `openingRecorded`, `entries[]` (`date`, `docType` PURCHASE_INVOICE | DEBIT_NOTE, `docNo`, `docId`, `branchId`, `branchName`, `debit`, `credit`, `balance`, `balanceSide` CR | DR | NIL), `totals {billed, debitNotes, outstanding, outstandingSide}`, `ageing {asOf, basis, creditDays, buckets[{label, fromDays, toDays, amount}], total, unappliedCredit}`, `branches[]`, `notes[]`, page envelope. Money is 4-dp decimal text, BigDecimal HALF_UP, never double. Permission `party.ledger.view` (OWNER, ACCOUNTANT, AUDITOR). Read-only, no new table, so nothing is audited.
- **It is built in the `reporting` module, not here:** `party` may not depend on `purchase` (purchase depends on `party::api`; Modulith would see a cycle), so `reporting.service.SupplierLedgerService` / `web.SupplierLedgerController` (base path `/api/v1/suppliers`, like the supplier price list in `purchase`) read through `party.api.SupplierLookup` + the new `party.api.SupplierTerms` (credit days, opening balance and side; implemented here by `SupplierTermsService`), `purchase.api.PurchaseLedgerSource` and `returns.api.DebitNoteLedgerSource`. Pure maths (running balance, FIFO ageing) is `common.money.SupplierLedgerMaths` with unit tests. See `reporting/AGENTS.md`.
- Codes: PARTY_SUPPLIER_NOT_FOUND (404; unknown id, a customer / doctor id and another tenant's supplier), PARTY_LEDGER_RANGE_INVALID (400, from after to), PARTY_LEDGER_RANGE_TOO_LONG (400, over `meno.party.ledger.max-range-days`, default 1100), PARTY_LEDGER_ASOF_INVALID (400, as-of in the future); a bad page / size / date / id is a plain 400.
- Configuration: `meno.party.ledger.ageing-buckets-days` (default 30,60,90; env `MENO_PARTY_LEDGER_AGEING_BUCKETS_DAYS`; positive, strictly increasing, 1 to 10 values) and `meno.party.ledger.max-range-days`.
- **Rules I set myself (mine, Prakalya to confirm):**
  - A POSTED purchase invoice is a credit (we owe more); a POSTED debit note a debit (we owe less). Drafts, reversed invoices and cancelled debit notes do not appear at all (simpler than listing them as "not counted"). Same-day documents: bills first, then debit notes. The balance is shown as an amount plus Cr / Dr / nil; a balance can turn Dr (the supplier owes us).
  - The supplier's opening balance (`party.opening_balance` + side, PTY-10) starts the statement. A From date makes everything before it a "balance brought forward" (opening + earlier documents). `totals` and `outstanding` are of the chosen period (outstanding = closing balance at the To date, the whole current balance when no dates are given). With `branchId` only that branch's documents count and the opening balance (the supplier's, not a branch's) is left out.
  - A page's running balance is always right: the service reads all of the supplier's posted documents (a supplier has at most some thousands) and slices after computing.
  - **Payments are not recorded** (no payment, voucher or journal exists), so "outstanding" is bills minus debit notes, before payments; the API's first note and the page banner say so.
  - Ageing covers every document up to `asOf` (default today, India time, Asia/Kolkata; a future date is refused), whatever From / To say. Basis: the purchase invoice has **no due date column**, so due date = invoice date + the supplier's credit days (`INVOICE_DATE_PLUS_CREDIT_DAYS`), or the invoice date when the supplier has no credit days (`INVOICE_DATE`). Days past due = `asOf` - due. Buckets: "Not yet due" (0 or less), then one per configured edge (1 to 30, 31 to 60, 61 to 90) and "Over 90 days". Debit notes (and a Dr opening balance) clear the oldest open bills first (FIFO by due date); a Cr opening balance has no date, counts as the oldest amount and falls in the last bucket; `unappliedCredit` is what debit notes exceed bills by.
- NOT built: supplier payments, vouchers, journal entries (accounting / payment modules are placeholders), cheque and bank reconciliation, the customer / retailer ledgers (other pages), the `/finance/ledgers/suppliers` all-suppliers payables view, export, a due date on the purchase invoice, TDS / interest. Opening balance is read as recorded; none recorded is shown as "not recorded".

## Supplier outstanding (PTY-06 + ACC-09, `/masters/suppliers/[id]/outstanding`, Hub BE #1316 / FE #1317, 17-12-2026, V202612171400)
- `GET /api/v1/suppliers/{id}/outstanding?asOf&branchId&page&size` (default size 50, max 200) answers the supplier's OPEN BILLS (the ledger has the statement): `supplier {id, name, gstin, creditDays}`, `asOf`, `basis` (INVOICE_DATE_PLUS_CREDIT_DAYS | INVOICE_DATE), `openingBalance {amount, side}`, `openingRecorded`, `openingStillOpen`, `bills[]` (`docId`, `docNo`, `docDate`, `dueDate`, `branchId`, `branchName`, `billAmount`, `settledByDebitNotes`, `openAmount`, `daysOverdue` (0 when not due), `bucketLabel`), `totals {billed, debitNotes, outstanding, outstandingSide, overdue, notYetDue, unappliedCredit}`, `ageing {buckets[{label, fromDays, toDays, amount}], total}`, `branches[]`, `notes[]`, page envelope. Money is 4-dp decimal text, never negative (a side says CR / DR / NIL). Read-only, no new table, nothing audited.
- Built in `reporting` beside the ledger (`SupplierOutstandingService` / `SupplierOutstandingController`, base path `/api/v1/suppliers`). It shares everything with the ledger: the loading of the supplier and its posted documents is `SupplierBooks`, and the FIFO is `SupplierLedgerMaths.settle` (the ledger's ageing now reads it too, so there is one FIFO). Only the bill list is paged; `totals` and `ageing` always cover every open bill.
- Permission `party.outstanding.view` (OWNER, ACCOUNTANT = PAGES.md "OW AC"). It is separate from `party.ledger.view` because the ledger also lets AUDITOR in and this payable view does not. Codes: PARTY_SUPPLIER_NOT_FOUND (404, unknown id, a customer / doctor id and another tenant's supplier), PARTY_LEDGER_ASOF_INVALID (400, as-of in the future, reused); a bad page / size / date / id is a plain 400. Ageing buckets are the ledger's `meno.party.ledger.ageing-buckets-days`.
- **Rules I set myself (mine, Prakalya to confirm):**
  - Same documents and rules as the ledger: only POSTED purchase invoices (Cr) and POSTED debit notes (Dr) dated up to `asOf` (default today in India, never the future); the branch filter leaves out the supplier's opening balance; a Cr opening balance has no date, counts as the oldest amount and lands in the last bucket (it is NOT a bill, so it is shown as `openingStillOpen`, not as a row); a Dr opening balance clears the oldest bills first.
  - Debit notes clear the oldest bills first by due date (FIFO). A bill is listed only while its `openAmount` is above zero; `settledByDebitNotes` = bill amount less open amount (it also includes a share of a Dr opening balance when one clears the bill, and the note says so). Due date = bill date + the supplier's credit days (the bill date when none is recorded); `daysOverdue` = `asOf` - due date, 0 when not yet due.
  - Bills are ordered by due date (oldest first), then bill number. `outstanding` is the whole balance as of the date (opening + bills - debit notes, side CR / DR / NIL); `overdue` + `notYetDue` = the amount still owed on bills and the opening balance (the "Not yet due" bucket and the rest of the ageing); `unappliedCredit` is what debit notes (and a Dr opening) exceed the bills by.
  - **Payments are not recorded** (no payment, voucher or journal exists), so "outstanding" is bills minus debit notes, before payments; the API's first note and the page banner say so.
- NOT built: **payment reminders** (second half of ACC-09: they need a messaging provider and recorded payments; the page says so), supplier payments, vouchers, journals, the all-suppliers payables view (`/finance/ledgers/suppliers`), customer / retailer receivables (other pages), export, print, interest or TDS.


## Supplier payments (ACC-02, 17-12-2026)
- Payments to a supplier live in the `payment` module (`/api/v1/supplier-payments`, page `/finance/payments?supplier=<id>`). The ledger and outstanding pages include them (see `reporting/AGENTS.md`); Supplier details, Ledger and Outstanding link to the Payments page ("Pay / Payments" with `payment.supplier.manage`, "Payments" with only `.view`). `SupplierLookup.names(tenantId, ids)` was added for it.
