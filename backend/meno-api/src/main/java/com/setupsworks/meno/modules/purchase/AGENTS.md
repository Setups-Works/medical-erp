# Module `purchase` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P3 · **Features:** PUR-01…11

## Built so far (04-12-2026, Goods received note, PUR-03 / DOC-02, Hub BE #1112)
- `goods_receipt` + `goods_receipt_line` (V202612031800, see DATA_MODEL.md) and `/api/v1/goods-receipts` (`GoodsReceiptController` / `GoodsReceiptService` / `GoodsReceiptStore`, rules in `domain/GoodsReceiptRules`, status `GoodsReceiptStatus`): `GET` list (filters `status`, `supplierId`, `branchId`, `q` on number / challan no / supplier name 2+ letters, `from` / `to`; page envelope), `GET /options` (manage), `GET /{id}` (ETag), `POST` create (DRAFT; number from the branch's `GRN` number series in the same transaction; `Idempotency-Key`), `POST /{id}/cancel` (`If-Match`, reason 1-200). Permissions `purchase.grn.view` / `.manage` (OWNER, BRANCH_MANAGER, INVENTORY_MANAGER). Audited (`GOODS_RECEIPT`: CREATE / UPDATE). Request records carry `@Schema(name = "GoodsReceipt...")`.
- **It is a RECORD ONLY.** There are no batch tables and no stock ledger yet, so a GRN creates no batch and writes no `inventory_movement`; status is DRAFT or CANCELLED (no RECEIVED / POSTED). NOT built: posting into batches / stock (will refuse an expired batch: `PURCHASE_BATCH_EXPIRED`), matching to a purchase order (PUR-14) and the supplier bill, edit a draft, print, scan / mobile receiving (WHS-19).
- Rules I set myself (Prakalya to confirm): receipt date is today and not editable; the challan / bill no. (up to 40) and date (not after today) are optional; at most 200 lines (`meno.purchase.grn.max-lines`); per line a batch no. (1-30 characters, per VALIDATION_AND_BUSINESS_RULES.md), expiry date required and after the manufacturing date when given, manufacturing date not in the future, MRP above 0 (below 1,000,000), quantities 0 or more (below 100,000, 3 decimals); something must have arrived (received + free + damaged above 0); damaged is part of received (damaged <= received); a line is short or excess, never both; short / excess / damaged are stored as entered (no PO to compare with yet); a medicine + batch + expiry appears once per GRN (case and edge spaces ignored); an already expired batch is allowed (VALIDATION doc says purchase entry blocks it; a GRN only records what physically arrived) and the line response says `expired: true` when expiry is before the receipt date; supplier must be an active SUPPLIER and each medicine active and not discontinued; the person must work at the branch (owner: all); idempotent replay needs the same supplier and number of lines, else `COMMON_IDEMPOTENCY_MISMATCH`; only a DRAFT can be cancelled and a cancelled GRN is final.
- Codes: PURCHASE_GRN_NOT_FOUND (404, also another tenant's), PURCHASE_GRN_LINES_REQUIRED, _TOO_MANY_LINES, _QTY_INVALID, _MRP_INVALID, _BATCH_INVALID, _EXPIRY_REQUIRED, _EXPIRY_BEFORE_MFG, _MFG_IN_FUTURE, _CHALLAN_NO_INVALID, _CHALLAN_DATE_INVALID, _NOTES_INVALID, _REASON_INVALID, _STATUS_INVALID, _DATE_RANGE_INVALID, _BRANCH_REQUIRED, _BRANCH_INVALID, _ITEM_REQUIRED (400), PURCHASE_GRN_ITEM_NOT_FOUND (404), _SUPPLIER_INACTIVE, _ITEM_INACTIVE, _DUPLICATE_BATCH, _NOTHING_RECEIVED, _DAMAGED_EXCEEDS_RECEIVED, _SHORT_AND_EXCESS, _NO_BRANCH, _NO_FINANCIAL_YEAR (422), _NOT_CANCELLABLE (409), plus PURCHASE_SEARCH_TOO_SHORT, PARTY_SUPPLIER_NOT_FOUND, CATALOG_ITEM_DISCONTINUED, TENANCY_NUMBER_SERIES_*, COMMON_VERSION_CONFLICT / _PRECONDITION_REQUIRED / _IDEMPOTENCY_MISMATCH.
- Allowed dependencies now also `identity::api` and `tenancy::api`. **Duplication to unify:** the purchase-order branch (feature/1102-purchase-orders) adds `tenancy.api.FinancialYearLookup` and `identity.api.BranchAccess`; this task added the same two jobs under other names (`tenancy.api.BranchFiscalYear`, `identity.api.UserBranches`, implemented with JDBC in `tenancy.service` / `identity.service`) so the branches merge cleanly. After both merge, keep one of each and point `GoodsReceiptService` at it.

## Built so far (03-12-2026, Supplier transactions, Hub BE #1092)
- Schema only for reading: `purchase_invoice` + `purchase_line` (V202612031200, see DATA_MODEL.md). **Nothing writes them yet**: entry, posting, batches, stock movements and import come with PUR-01…11 (Kamesh). The write side must keep the CHECKs (`posted_at` null exactly while DRAFT) and never edit a posted row (reverse it).
- `purchase.api.PurchaseHistory` (read-only facade: `totals`, `invoices`, `items` + counts for one supplier; drafts never show, reversed are listed but not counted in totals or items) over `PurchaseQueries` (JDBC). Used by `reporting`. Module has no allowed dependencies yet.

## Built so far (03-12-2026, Supplier price list, PTY-11, Hub BE #1094)
- `supplier_item_rate` (V202612031400, see DATA_MODEL.md) and `/api/v1/suppliers/{supplierId}/prices` (`SupplierPriceController`, base path shared with party's supplier controller): `GET` (medicines with an agreed rate or a posted purchase from the supplier, by name; `q` 2+ letters; page envelope; `agreedRate`, `version`, `lastRate`, `lastDate`, `lastDocNo` as decimal text), `PUT /{itemId}` (body `agreedRate`; creates, or changes with `If-Match` = version; same rate = no new version, no audit), `DELETE /{itemId}` (`If-Match`). Permissions `purchase.supplierprice.view` / `.manage` (OWNER, INVENTORY_MANAGER). Every write is audited (`SUPPLIER_PRICE`: CREATE / UPDATE / DELETE with before / after).
- Codes: PURCHASE_RATE_INVALID (400, field `agreedRate`), PURCHASE_SEARCH_TOO_SHORT (400), PURCHASE_ITEM_NOT_FOUND (404), PURCHASE_PRICE_NOT_FOUND (404), PURCHASE_ITEM_INACTIVE (422); unknown / customer / another tenant's supplier = PARTY_SUPPLIER_NOT_FOUND (404). Allowed dependencies now `audit::api`, `catalog::api` (new `CatalogFacade.findItem`), `party::api` (`SupplierLookup`).
- Rules I set myself (Prakalya to confirm): the agreed rate is the PTR before GST, above 0, up to 4 decimals and 10 whole digits; one agreed rate per supplier and medicine; an inactive medicine can't get a new agreed rate (an existing one can still be changed or removed); removing deletes the row (the audit trail keeps the old value); the last rate is the latest posted line by invoice date, a reversed or draft invoice never counts. NOT built: showing the rates (and flagging deviations) during purchase entry (PUR-xx, PTY-14), validity dates, schemes, discounts, a rate history.

## Built so far (03-12-2026, Purchase dashboard, PUR-12, Hub BE #1100)
- `GET /api/v1/dashboard/purchase` (`PurchaseDashboardController` + `PurchaseDashboardService`), permission `purchase.dashboard.view` (V202612031500: OWNER, BRANCH_MANAGER, INVENTORY_MANAGER; no schema change). Four tiles, each `NOT_AVAILABLE` with a null value and a plain-English reason (never a fake 0): `OPEN_POS` (needs purchase orders), `PENDING_GRNS` (needs goods received notes), `PAYABLES_DUE` (needs supplier payments and due dates; `purchase_invoice` has no due date or paid amount yet), `PRICE_CHANGES` (needs posted purchase lines to compare with the last rate).
- The tiles turn real, one by one, as the PO, GRN, payables and invoice-posting tasks land; change `tiles()` and keep `value` a decimal string. No thresholds or business rules were invented here (what counts as "due" or as a price change is still to be confirmed).

## Purpose
Purchase orders, purchase invoices, GRN, CSV import, posting and reversal.

## Owns tables
purchase_order(+line), purchase_invoice(+line), goods_receipt(+line), import_job, supplier_item_map

## Public API (`purchase.api`)
PurchaseFacade

## Events published
PurchasePosted, PurchaseReversed

## Allowed dependencies
catalog::api, party::api, pricing::api, taxation::api, inventory::api, files::api, tenancy::api

## Error codes
PURCHASE_DUPLICATE_SUPPLIER_INVOICE, PURCHASE_ALREADY_POSTED, PURCHASE_BATCH_EXPIRED

## Module rules
1. Posting creates/updates batches and writes inventory movements in the same transaction.
2. Duplicate check on (supplier, supplier_invoice_no, FY).
3. Landed cost includes free goods and allocated charges.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
