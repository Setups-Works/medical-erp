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

## Built so far (P4, Sales invoice details, POS-20 second half + POS-11 share, Hub BE #1208 / FE #1209, 08-12-2026)
- **Read side only, no migration, no new permission** (`sales.invoice.view`). `GET /api/v1/sales/invoices/{id}` (same controller / service / `SalesInvoiceStore` JDBC as the list; `find` reuses the list's `FROM` with the draft filter, `lines` reads `sales_line` ordered by `line_no`). Answer `{ id, docNo, docDate, branchId, branchName, companyId, companyName, status, saleType, customer: { partyId, name, gstin }, paymentMode, lines: [{ id, lineNo, itemId, itemName, batchNo, expiryDate, qty, freeQty, mrp, rate, discountPct, discount, gstRate, taxable, cgst, sgst, igst, lineTotal }], totals: { gross, discount, taxable, cgst, sgst, igst, cess, tax, roundOff, net }, postedAt, cancelledAt, cancelReason, createdByName, version, actions: [{ key: REPRINT | SHARE_WHATSAPP | SHARE_SMS | CANCEL, available: false, reason }] }` plus `ETag: "<version>"`. Money, quantities and rates are 4-decimal text (`tax` = CGST + SGST + IGST + cess, `net` = grand total after round-off, same meaning as the list). A line keeps what was sold (item name, batch, expiry, rates); nothing is read from today's masters.
- Codes: SALES_INVOICE_NOT_FOUND (404: unknown id, a DRAFT, or another tenant's invoice, all the same answer); a malformed id is a plain 400; COMMON_PERMISSION_DENIED (403). Read only, so no audit.
- **Rules I set myself (mine, Prakalya to confirm):** (1) A draft is a 404 here as in the list. (2) The customer is the name kept on the invoice, else the party's name; `partyId` null = walk-in (the screen says "Walk-in customer"). (3) The customer's state name is **not** shown: no facade gives it cheaply and `party` is not this module's table (add it with the e-invoice / place-of-supply work). (4) `companyName` = the company's legal name and `createdByName` = the user's full name, both read by tenant-scoped joins on `company` / `app_user` (same read-join style as the list's `branch` / `party`; `taxation` already reads `app_user` this way); a deleted or unknown creator is null. (5) The share action is split by channel (SHARE_WHATSAPP, SHARE_SMS) on the details, while the list keeps one SHARE. (6) All actions stay `available: false`; what makes them available (permission, status, time window) is still undecided. (7) `paymentMode` is the snapshot label only (no collections yet).
- NOT built: reprint (POS-25 / POS-27), WhatsApp / SMS share (POS-11 providers), cancel through a credit note, payments received against the invoice, e-invoice fields, wholesale fields, the customer's state, prescription / doctor and the batch's current stock.

## Built so far (P4, Sales invoice list, POS-20, Hub BE #1206 / FE #1207, 07-12-2026)
- **Read side only.** `V202612082000__sales_invoice.sql`: tables `sales_invoice` + `sales_line` (see DATA_MODEL.md) and permission `sales.invoice.view` (OWNER, BRANCH_MANAGER, PHARMACIST, BILLING_OPERATOR, ACCOUNTANT; PAGES.md also lists the auditor (AU), but **no AUDITOR role exists yet**, so give it the permission when the role is added). **POS billing, posting (price -> tax -> stock -> number), credit notes, printing and sharing are NOT built, so no invoice can exist**: the list is empty for real tenants; only tests insert rows. The write side must keep the CHECKs (`posted_at` null exactly while DRAFT; `cancelled_at` + `cancel_reason` exactly when CANCELLED) and never edit a posted row (cancel it through a credit note).
- `GET /api/v1/sales/invoices` (`SalesInvoiceController` -> `SalesInvoiceService` -> `SalesInvoiceStore` JDBC; pure rules in `domain/SalesInvoiceRules`; limit in `SalesProperties` = `meno.sales.invoice-max-range-days`, env `MENO_SALES_INVOICE_MAX_RANGE_DAYS`, default 366). Filters `q` (document number, customer name or customer GSTIN, 2+ characters), `status` (POSTED, CANCELLED or ALL, any case; default ALL), `partyId` (a CUSTOMER or RETAILER), `branchId`, `from` / `to` (yyyy-MM-dd on `doc_date`, inclusive), `page` (0-based), `size` (default 25, max 100). Answer: `{ items: [{ id, docNo, docDate, branchId, branchName, customerName, customerGstin, partyId, status, lineCount, gross, discount, taxable, tax, roundOff, net, postedAt }], page, size, totalItems, totalPages, summary: { invoiceCount, netTotal, cancelledCount }, actions: [{ key: REPRINT | SHARE | CANCEL, available: false, reason }] }`. Money is 4-decimal text (`gross` = before discount, `tax` = CGST + SGST + IGST + cess, `net` = `grand_total` after round-off, which may be negative to round). Newest first (`doc_date` desc, then id desc). Read only, so no audit.
- Codes: SALES_SEARCH_TOO_SHORT, SALES_STATUS_INVALID (field `status`), SALES_DATE_RANGE_INVALID (field `from`; from after to, or both given and longer than the limit) (all 400); SALES_BRANCH_NOT_FOUND, SALES_CUSTOMER_NOT_FOUND (404, also another tenant's, a supplier's or a doctor's id); COMMON_PERMISSION_DENIED (403).
- **Rules I set myself (mine, Prakalya to confirm):** (1) drafts are never listed (a draft is not an invoice yet); ALL = POSTED + CANCELLED; DRAFT is a 400. (2) The summary covers the whole filtered set, not the page; `netTotal` leaves CANCELLED invoices out (the credit note reverses them), `invoiceCount` and `totalItems` count them. (3) Lifecycle DRAFT -> POSTED -> CANCELLED (no DRAFT -> CANCELLED); cancelled invoices stay listed with their status. (4) From / to are on the invoice date, an India business day (`doc_date` is a date, not a timestamp: a bill made at 00:15 IST belongs to the day printed on it whatever UTC says); no dates = no limit; one open end is allowed; both ends longer than the limit = 400. (5) Invoices of every branch of the tenant are listed (no user-branch scoping of reads yet, same as purchase). (6) The customer name shown is the one kept on the invoice (`customer_name`), else the customer's own name; null means "Walk-in customer" (`party_id` null). (7) The search also matches the GSTIN kept on the invoice. (8) `sale_type` RETAIL | WHOLESALE (DATA_MODEL.md) is stored but not shown or filtered yet. (9) A cancel / reprint / share action is advertised but `available: false` with a reason until those exist; what makes them available (permission, status, time window) is not decided. (10) The tax-document identity `grand_total = taxable + tax + round_off` is NOT a CHECK: retail MRP-inclusive pricing and cess rules are not confirmed (CALCULATIONS.md).
- NOT built: POS billing and posting, held bills, reprint (POS-25 / POS-27), share, cancel through a credit note, payment modes and collections (`payment_mode_label` is a snapshot column only), e-invoice, wholesale fields (transport, salesman, terms, due date), a branch filter on the screen (the branch list needs `tenancy.branch.view`, which a counter user does not have), export.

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
SALES_SEARCH_TOO_SHORT, SALES_STATUS_INVALID, SALES_DATE_RANGE_INVALID, SALES_BRANCH_NOT_FOUND, SALES_CUSTOMER_NOT_FOUND, SALES_INVOICE_NOT_FOUND,
SALES_CREDIT_LIMIT_EXCEEDED, SALES_RX_REQUIRED, SALES_ALREADY_POSTED, SALES_EDITION_REQUIRED

## Module rules
1. Posting: price → tax → compliance check → consume stock → number → save → event, all in one transaction.
2. Idempotency-Key mandatory on post.
3. Retail vs wholesale behaviour switched by edition, not by duplicated code.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
