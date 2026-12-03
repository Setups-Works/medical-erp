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
