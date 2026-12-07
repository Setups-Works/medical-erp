# Module `sales` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P4–P5 · **Features:** POS-*, WHS-*

## Purpose
Retail POS invoices, held bills (built, POS-09), wholesale orders → invoices, deliveries, e-invoice requests.

## Owns tables
sales_invoice(+line), held_bill, sales_order(+line), delivery

## Public API (`sales.api`)
SalesFacade

## Events published
InvoicePosted, InvoiceCancelled, OrderConfirmed

## Allowed dependencies
catalog::api, party::api, pricing::api, taxation::api, inventory::api, compliance::api, tenancy::api

## Built so far (P4, Retail dashboard, Hub BE #1164, 06-12-2026)
- `V202612061300__sales_dashboard_view.sql`: permission `sales.dashboard.view` (OWNER, BRANCH_MANAGER, PHARMACIST, BILLING_OPERATOR: the page's OW BM PH BO). No schema change.
- `GET /api/v1/dashboard/retail` -> `{ tiles: [{ key, status, value, reason }] }` for COUNTER_SALES, BILLS_TODAY, COLLECTIONS_BY_MODE, RETURNS and TOP_ITEMS. Sales invoices, collections and returns don't exist, so every tile is `NOT_AVAILABLE`, `value` null, with a plain reason; nothing is shown as 0. A real value will be a decimal string, never a number. `RetailDashboardService` (permission check, tiles in one method) + `RetailDashboardController`. The module declares no dependency yet.
- Not built: real figures, branch / date filters, anything that needs `sales_invoice`.

## Built so far (P2, Salesman management / document masters, Hub BE #1182, 07-12-2026)
- `V202612074000__sales_document_masters.sql`: tables `salesman`, `transporter`, `terms_condition`, `narration`, `payment_mode` (see DATA_MODEL.md) and permissions `sales.master.view` (OWNER, BRANCH_MANAGER, ACCOUNTANT) / `sales.master.manage` (OWNER). Nothing seeded.
- `GET|POST /api/v1/document-masters/{kind}` and `PUT /api/v1/document-masters/{kind}/{id}`, kind = `salesmen`, `transporters`, `terms-and-conditions`, `narrations`, `payment-modes`. Lists are page envelopes (`q`, `active`). One `DocumentMasterService` + `DocumentMasterStore` (JDBC) + `MasterKind` enum (table, fields, name limit, error key). Fields a kind does not carry are ignored. Whole-set PUT, `If-Match` = version, unchanged save = no new version and no audit entry. Audit entities SALESMAN, TRANSPORTER, TERMS_CONDITION, NARRATION, PAYMENT_MODE (Activity group "Document masters").
- Rules (the builder's, Prakalya to confirm): never deleted, only inactive; name unique ignoring case and spaces; code (salesman, payment mode) upper-case, unique; mobile stored +91 + 10 digits; commission 0..100 with up to 2 decimals, empty = not set; transporter GSTIN optional with the GSTIN rule; terms text up to 2000 characters. MODULES.md lists `payment_mode` under `payment` and `salesman` under `fieldsales`; they live here until those modules have code (move the tables then).
- Not built: commission report and vouchers (WHS-09, DOC-03), routes, default terms per document, payment mode kind / ledger link, transporter defaults on parties (PTY-26).

## Built so far (P4, Suspended bills, Hub BE #1216, 08-12-2026)
- `V202612083000__sales_held_bill.sql`: tables `held_bill` and `held_bill_line` (see DATA_MODEL.md), permissions `sales.held.view` / `sales.held.manage` (OWNER, BRANCH_MANAGER, PHARMACIST, BILLING_OPERATOR: the page's OW BM PH BO).
- `GET /api/v1/sales/held-bills` (status HELD default | DISCARDED | ALL, branchId, q on label / customer name / medicine name 2+ characters, mine, page / size default 25 max 100) -> page envelope + `summary {openCount, discardedCount}` (follows branchId and mine, not status or q) + `actions [{key RESUME, available false, reason}]` + `limits {maxLines, maxOpenPerBranch}`; `GET /{id}` (ETag = version, header + lines); `POST` hold (Idempotency-Key UUID, per business and person; 201 + Location + ETag, replay 200 + `Idempotent-Replayed: true`); `POST /{id}/discard` (If-Match). `HeldBillService` (permissions, rules, audit), `HeldBillStore` (JDBC), `HeldBillRules` (field rules, pure), `HeldBillProperties`.
- Cross-module reads through `api` facades: `catalog::api CatalogFacade.findItem`, `inventory::api BatchLookup`, `party::api CustomerLookup` (added for this page), `tenancy::api BranchDirectory`, `identity::api BranchAccess`, `audit::api AuditPeople` (names of who held / discarded).
- Audit entity `HELD_BILL` (CREATE with the lines, DISCARD with before / after status), Activity group "Sales".
- Rules (the builder's, Prakalya to confirm):
  1. A held bill reserves NO stock (INV-17 stock reservation is P5), works out NO price or tax and takes NO invoice number. Lines keep quantity, free quantity, MRP, rate and discount exactly as the POS sent them (a snapshot, never recomputed); the medicine name and batch number are snapshotted from the server's records, and a customer's name from the customer master (a walk-in may carry a typed name).
  2. It is read-only: to change it, hold a new one. Discard is soft (status DISCARDED, kept on record, never deleted). RESUMED is set by the POS screen later; nothing writes it today. Nothing expires automatically.
  3. Who may discard: any holder of `sales.held.manage`, not only the person who held it (counters change shifts).
  4. Limits are configuration: `meno.sales.held-max-lines` (default 100, 422 SALES_HELD_TOO_MANY_LINES) and `meno.sales.held-max-open` (default 50 open bills per branch, 409 SALES_HELD_LIMIT_REACHED; holds at one branch are serialised by an advisory lock so two at once can't pass the limit). Label up to 60 characters, notes up to 200, customer name up to 200, none with control characters; qty above 0 and below 100000 (4 decimals), free qty 0 or more, MRP / rate 0 to below 10 million, discount 0..100.
  5. The medicine must be active (a discontinued one is allowed: the POS refuses it on resume); a batch must be of the line's medicine and of the bill's branch; a customer must be an active customer or retailer. The bill belongs to a branch the person works at (branchId may be left out when they work at one); a branch of another business is 404, one the person does not work at is 400.
  6. Discard checks "not held" before the version, so a bill someone else just discarded answers SALES_HELD_NOT_HELD, not a version conflict.
- Not built: resuming a held bill into a bill (needs the POS screen `/sales/pos`; the page shows 'Not built yet'), holding from the counter (the POS calls `POST`), stock reservation, a branch filter limited to the person's own branches, automatic clean-up of old discarded bills.

## Error codes
SALES_<KIND>_NOT_FOUND / _CODE_TAKEN / _NAME_TAKEN (KIND = SALESMAN, TRANSPORTER, TERMS, NARRATION, PAYMENT_MODE), SALES_MASTER_KIND_UNKNOWN, SALES_MASTER_NAME_REQUIRED / _NAME_INVALID / _CODE_REQUIRED / _CODE_INVALID / _MOBILE_INVALID / _EMAIL_INVALID / _COMMISSION_INVALID / _GSTIN_INVALID / _BODY_REQUIRED / _BODY_INVALID,
SALES_HELD_NOT_FOUND / _BRANCH_NOT_FOUND / _ITEM_NOT_FOUND / _BATCH_NOT_FOUND / _PARTY_NOT_FOUND, SALES_HELD_NOT_HELD / _LIMIT_REACHED, SALES_HELD_TOO_MANY_LINES / _ITEM_INACTIVE / _BATCH_MISMATCH / _PARTY_INACTIVE / _NO_BRANCH, SALES_HELD_SEARCH_TOO_SHORT / _STATUS_INVALID / _LINES_REQUIRED / _ITEM_REQUIRED / _BRANCH_REQUIRED / _BRANCH_INVALID / _QTY_INVALID / _FREE_QTY_INVALID / _AMOUNT_INVALID / _DISCOUNT_INVALID / _LABEL_INVALID / _NOTES_INVALID / _CUSTOMER_NAME_INVALID,
SALES_CREDIT_LIMIT_EXCEEDED, SALES_RX_REQUIRED, SALES_ALREADY_POSTED, SALES_EDITION_REQUIRED

## Module rules
1. Posting: price → tax → compliance check → consume stock → number → save → event, all in one transaction.
2. Idempotency-Key mandatory on post.
3. Retail vs wholesale behaviour switched by edition, not by duplicated code.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
