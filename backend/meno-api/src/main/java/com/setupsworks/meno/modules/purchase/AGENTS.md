# Module `purchase` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P3 · **Features:** PUR-01…11

## Built so far (03-12-2026, Supplier transactions, Hub BE #1092)
- Schema only for reading: `purchase_invoice` + `purchase_line` (V202612031200, see DATA_MODEL.md). **Nothing writes them yet**: entry, posting, batches, stock movements, GRN and import come with PUR-01…11 (Kamesh). The write side must keep the CHECKs (`posted_at` null exactly while DRAFT) and never edit a posted row (reverse it).
- `purchase.api.PurchaseHistory` (read-only facade: `totals`, `invoices`, `items` + counts for one supplier; drafts never show, reversed are listed but not counted in totals or items) over `PurchaseQueries` (JDBC). Used by `reporting`. Module has no allowed dependencies yet.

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
