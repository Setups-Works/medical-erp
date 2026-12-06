# Module `sales` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P4–P5 · **Features:** POS-*, WHS-*

## Purpose
Retail POS invoices, held bills, wholesale orders → invoices, deliveries, e-invoice requests.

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

## Error codes
SALES_<KIND>_NOT_FOUND / _CODE_TAKEN / _NAME_TAKEN (KIND = SALESMAN, TRANSPORTER, TERMS, NARRATION, PAYMENT_MODE), SALES_MASTER_KIND_UNKNOWN, SALES_MASTER_NAME_REQUIRED / _NAME_INVALID / _CODE_REQUIRED / _CODE_INVALID / _MOBILE_INVALID / _EMAIL_INVALID / _COMMISSION_INVALID / _GSTIN_INVALID / _BODY_REQUIRED / _BODY_INVALID,
SALES_CREDIT_LIMIT_EXCEEDED, SALES_RX_REQUIRED, SALES_ALREADY_POSTED, SALES_EDITION_REQUIRED

## Module rules
1. Posting: price → tax → compliance check → consume stock → number → save → event, all in one transaction.
2. Idempotency-Key mandatory on post.
3. Retail vs wholesale behaviour switched by edition, not by duplicated code.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
