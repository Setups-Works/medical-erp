# Module `purchase` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P3 · **Features:** PUR-01…11

## Built so far (03-12-2026, Supplier transactions, Hub BE #1092)
- Schema only for reading: `purchase_invoice` + `purchase_line` (V202612031200, see DATA_MODEL.md). **Nothing writes them yet**: entry, posting, batches, stock movements, GRN and import come with PUR-01…11 (Kamesh). The write side must keep the CHECKs (`posted_at` null exactly while DRAFT) and never edit a posted row (reverse it).
- `purchase.api.PurchaseHistory` (read-only facade: `totals`, `invoices`, `items` + counts for one supplier; drafts never show, reversed are listed but not counted in totals or items) over `PurchaseQueries` (JDBC). Used by `reporting`. Module has no allowed dependencies yet.

## Built so far (03-12-2026, Supplier price list, PTY-11, Hub BE #1094)
- `supplier_item_rate` (V202612031400, see DATA_MODEL.md) and `/api/v1/suppliers/{supplierId}/prices` (`SupplierPriceController`, base path shared with party's supplier controller): `GET` (medicines with an agreed rate or a posted purchase from the supplier, by name; `q` 2+ letters; page envelope; `agreedRate`, `version`, `lastRate`, `lastDate`, `lastDocNo` as decimal text), `PUT /{itemId}` (body `agreedRate`; creates, or changes with `If-Match` = version; same rate = no new version, no audit), `DELETE /{itemId}` (`If-Match`). Permissions `purchase.supplierprice.view` / `.manage` (OWNER, INVENTORY_MANAGER). Every write is audited (`SUPPLIER_PRICE`: CREATE / UPDATE / DELETE with before / after).
- Codes: PURCHASE_RATE_INVALID (400, field `agreedRate`), PURCHASE_SEARCH_TOO_SHORT (400), PURCHASE_ITEM_NOT_FOUND (404), PURCHASE_PRICE_NOT_FOUND (404), PURCHASE_ITEM_INACTIVE (422); unknown / customer / another tenant's supplier = PARTY_SUPPLIER_NOT_FOUND (404). Allowed dependencies now `audit::api`, `catalog::api` (new `CatalogFacade.findItem`), `party::api` (`SupplierLookup`).
- Rules I set myself (Prakalya to confirm): the agreed rate is the PTR before GST, above 0, up to 4 decimals and 10 whole digits; one agreed rate per supplier and medicine; an inactive medicine can't get a new agreed rate (an existing one can still be changed or removed); removing deletes the row (the audit trail keeps the old value); the last rate is the latest posted line by invoice date, a reversed or draft invoice never counts. NOT built: showing the rates (and flagging deviations) during purchase entry (PUR-xx, PTY-14), validity dates, schemes, discounts, a rate history.

## Built so far (03-12-2026, Purchase dashboard, PUR-12, Hub BE #1100)
- `GET /api/v1/dashboard/purchase` (`PurchaseDashboardController` + `PurchaseDashboardService`), permission `purchase.dashboard.view` (V202612031500: OWNER, BRANCH_MANAGER, INVENTORY_MANAGER; no schema change). Four tiles, each `NOT_AVAILABLE` with a null value and a plain-English reason (never a fake 0): `OPEN_POS` (needs purchase orders), `PENDING_GRNS` (needs goods received notes), `PAYABLES_DUE` (needs supplier payments and due dates; `purchase_invoice` has no due date or paid amount yet), `PRICE_CHANGES` (needs posted purchase lines to compare with the last rate).
- The tiles turn real, one by one, as the PO, GRN, payables and invoice-posting tasks land; change `tiles()` and keep `value` a decimal string. No thresholds or business rules were invented here (what counts as "due" or as a price change is still to be confirmed).

## Built so far (03-12-2026, Purchase orders, PUR-01, Hub BE #1102 + #1104)
- Tables `purchase_order` + `purchase_order_line` (V202612031600, see DATA_MODEL.md); `document_type` option `PO`; permissions `purchase.order.view` / `purchase.order.manage` (OWNER, BRANCH_MANAGER, INVENTORY_MANAGER, as PAGES.md says OW BM IM for both pages). Audit entity `PURCHASE_ORDER` (CREATE with the whole order after; UPDATE with before / after status for issue and cancel).
- `/api/v1/purchase-orders` (`PurchaseOrderController` -> `PurchaseOrderService` -> `PurchaseOrderStore` JDBC, rules in `domain.PurchaseOrderRules` / `PurchaseOrderStatus`): `GET` list (page envelope, newest first; filters `status`, `supplierId`, `branchId`, `q` = order number or supplier name 2+ letters, `from` / `to` order date), `GET /options` (branches the person may order for, `maxLines`, `notesMaxLength`, `reasonMaxLength`, `statuses`), `GET /{id}` (header, supplier, lines with item name; ETag = version), `POST` create (201 + `Location` + ETag; `Idempotency-Key` replay = 200), `POST /{id}/issue`, `POST /{id}/cancel` (`{ reason }`), both with `If-Match` (missing 428, stale 409 COMMON_VERSION_CONFLICT). Money and quantities are decimal text (money 4 decimals, qty 3). The screen defaults each line's rate from `GET /api/v1/suppliers/{id}/prices` (`agreedRate`); the server stores what is sent.
- New api pieces: `tenancy.api.FinancialYearLookup` (the FY of a branch on a date), `identity.api.BranchAccess` (which branches a person works at; the owner works at all). Allowed dependencies now also `identity::api`, `tenancy::api` (`NumberSeriesFacade`, `BranchDirectory`).
- Codes: PURCHASE_ORDER_NOT_FOUND (404), PURCHASE_ORDER_ITEM_NOT_FOUND (404), PARTY_SUPPLIER_NOT_FOUND (404, unknown / customer / another tenant's), PURCHASE_ORDER_LINES_REQUIRED / _TOO_MANY_LINES / _QTY_INVALID / _RATE_INVALID / _EXPECTED_DATE_INVALID / _REASON_INVALID / _STATUS_INVALID / _DATE_RANGE_INVALID / _BRANCH_REQUIRED / _BRANCH_INVALID, PURCHASE_SEARCH_TOO_SHORT (400), PURCHASE_ORDER_DUPLICATE_ITEM / _ITEM_INACTIVE / _SUPPLIER_INACTIVE / _NO_LINES / _NO_BRANCH / _NO_FINANCIAL_YEAR, CATALOG_ITEM_DISCONTINUED, COMMON_IDEMPOTENCY_MISMATCH (422), PURCHASE_ORDER_NOT_DRAFT / _NOT_CANCELLABLE, COMMON_VERSION_CONFLICT, TENANCY_NUMBER_SERIES_MISSING / _INACTIVE / _EXHAUSTED (409, friendly text from tenancy), COMMON_PRECONDITION_REQUIRED (428). Field-level failures carry `field` (e.g. `lines[2].qty`).
- **Rules I set myself (mine, Prakalya to confirm; each also marked with a warning sign in the javadoc of `PurchaseOrderService` / `PurchaseOrderRules`):**
  1. A PO is not a tax document: no GST, discount, free quantity or round-off; `amount` = `qty x rate` at 4 decimals half up, `subtotal` = sum of the stored amounts.
  2. Quantity above 0, below 100000, up to 3 decimals. Rate (expected PTR before GST) 0 or more, below 1000000, up to 4 decimals (zero allowed: not agreed yet). The bounds keep 200 lines inside numeric(18,4).
  3. At most 200 lines (`meno.purchase.order.max-lines`), a medicine once per order (422, error on the later line), at least one line, notes up to 500, cancel reason 1 to 200 characters.
  4. Status machine: DRAFT -> ISSUED -> CANCELLED, DRAFT -> CANCELLED; a cancelled order is final; nothing is deleted. Issue needs at least one line and a still-active supplier; cancel does not (so a person can clean up).
  5. The order date is today (Clock) and can't be chosen; `expectedDate` is today or later. The financial year is the one of the branch's company that contains today (422 NO_FINANCIAL_YEAR otherwise; closed years are not blocked).
  6. Supplier must be an active SUPPLIER of the tenant (unknown / customer / another tenant's = 404, inactive = 422); medicine must be active and not discontinued (`CatalogFacade.findItem`).
  7. Branch: there is no "current branch" in `TenantContext` yet, so the body may carry `branchId`, but only a branch the person works at (`identity.api.BranchAccess`; the owner works at all) is accepted; left out it is the person's only branch; several = 400 BRANCH_REQUIRED, none = 422 NO_BRANCH. **This is a deliberate exception to "branch only from TenantContext" until a current-branch concept exists.** Lists and details show the orders of every branch of the tenant (with the branch), not only the person's own; user-branch scoping of reads is not enforced anywhere yet.
  8. Number: the "PO" series of the branch and financial year (`NumberSeriesFacade.next`, same transaction, so a failed create gives it back). Nothing provisions a PO series (nor an INV / PUR one: tenancy seeds no series and creates none at branch / FY creation), so until the owner adds one under /admin/number-series the create answers 409 TENANCY_NUMBER_SERIES_MISSING. A default series per branch and year at onboarding is a follow-up.
  9. Idempotency-Key (UUID header, optional): same key again returns the first order with 200 and takes no new number; the same key for another supplier is 422 COMMON_IDEMPOTENCY_MISMATCH. Stored in `purchase_order.idempotency_key` (unique per tenant). There is no generic Idempotency filter in `common/web` yet.
  10. Viewing and managing are separate permissions but the default roles get both.
- NOT built: editing a draft (lines or header), email / WhatsApp / print of the PO (PUR-01 second half), reorder suggestions and the short book (PUR-11, MKT-01), receiving against an order and tracking (PUR-13 / `/purchase/orders/[id]`), merge (PUR-19), approval or limits, a per-tenant "default PO series", a database trigger forbidding edits of a cancelled order (the service never does; add when edit-draft arrives), a CHECK that `subtotal` equals the sum of its lines (the service computes it in the same transaction).

## Built so far (04-12-2026, Purchase invoices list, PUR-02, Hub BE #1108)
- `GET /api/v1/purchase-invoices` (`PurchaseInvoiceController` -> `PurchaseInvoiceService` -> `PurchaseInvoiceStore` JDBC; status in `domain.PurchaseInvoiceStatus`), permission `purchase.invoice.view` (V202612031700: OWNER, BRANCH_MANAGER, INVENTORY_MANAGER, ACCOUNTANT, as PAGES.md says OW BM IM AC; no schema change). Page envelope, newest first (`doc_date` desc, then id desc); filters `status` (DRAFT / POSTED / REVERSED, any case), `supplierId`, `branchId`, `q` (our document number, the supplier's invoice number or the supplier name, 2+ letters), `from` / `to` on `doc_date` (inclusive). Items: `id, branchId, branchName, docNo, docDate, supplierId, supplierName, supplierInvoiceNo, supplierInvoiceDate, status, taxableTotal, taxTotal (cgst + sgst + igst + cess), discountTotal, grandTotal` (money as 4-decimal text) and `version`. No totals block. A supplier or branch id of another tenant is just a filter that matches nothing.
- Codes: PURCHASE_SEARCH_TOO_SHORT, PURCHASE_INVOICE_STATUS_INVALID (field `status`), PURCHASE_INVOICE_DATE_RANGE_INVALID (all 400), COMMON_PERMISSION_DENIED (403). Read only, so no audit.
- **No invoice can exist until invoice entry lands, so the list is empty in practice** (only tests insert rows). NOT built: the entry form (PUR-02), invoice details (`GET /{id}`), post / reverse, import (PUR-04), batch and expiry handling, stock movements, duplicate supplier-invoice check on entry, a totals block.
- Rules I set myself (mine, Prakalya to confirm): drafts ARE listed on this page (the supplier register hides them) and reversed invoices are listed with their status; invoices of every branch of the tenant show (no user-branch scoping of reads yet, as for purchase orders); the search also matches the supplier's invoice number.

## Purpose
Purchase orders, purchase invoices, GRN, CSV import, posting and reversal.

## Owns tables
purchase_order(+line), purchase_invoice(+line), goods_receipt(+line), import_job, supplier_item_map

## Public API (`purchase.api`)
PurchaseFacade

## Events published
PurchasePosted, PurchaseReversed

## Allowed dependencies
audit::api, catalog::api, identity::api, party::api, tenancy::api (built); planned: pricing::api, taxation::api, inventory::api, files::api

## Error codes
PURCHASE_DUPLICATE_SUPPLIER_INVOICE, PURCHASE_ALREADY_POSTED, PURCHASE_BATCH_EXPIRED

## Module rules
1. Posting creates/updates batches and writes inventory movements in the same transaction.
2. Duplicate check on (supplier, supplier_invoice_no, FY).
3. Landed cost includes free goods and allocated charges.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
