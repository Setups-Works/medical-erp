# Module `reporting` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P3+ · **Features:** RPT-01…12

## Built so far (09-12-2026, Batch-wise sales and traceability, RPT-14 first slice, Hub BE #1262)
- `GET /api/v1/reports/sales/batches?branchId&from&to&q&page&size` (`BatchSalesReportController`, `BatchSalesReportService`): one row per batch (medicine + batch number, any branch, any letter case) from POSTED invoice lines with a batch: `qty`, `freeQty`, `invoiceCount`, `expiryDate`, `lastSoldOn`; latest sale first. `GET /api/v1/reports/sales/batches/recipients?itemId&batchNo&branchId&from&to&page&size`: who received one batch, one row per bill line, newest first (`customerName` empty for a nameless walk-in sale). Permission `reporting.batch.view` (V202612091700: OWNER, BRANCH_MANAGER, INVENTORY_MANAGER; the Auditor role is not seeded yet). Reads only through `sales::api` (`SalesBatchHistory`; reporting allows `sales::api`). Codes `REPORTING_RANGE_INVALID`, `REPORTING_SEARCH_TOO_SHORT`, `REPORTING_BATCH_NO_INVALID` (400); an unknown or another tenant's medicine / branch id gives an empty result. No schema change.
- Rules (mine, Prakalya to confirm): cancelled and draft invoices excluded; a batch spans branches; dates are the invoice date, inclusive; quantities are bill quantities (returns are not netted off); `q` matches batch number, medicine name or code. Empty until billing posts invoices. **Not built:** the batch stock / balance next to the sales, blocking or recalling from here (INV-20), customer phone, export, returns netted off.

## Built so far (05-12-2026, Purchase report supplier-wise, RPT-03, Hub BE #1130)
- `GET /api/v1/reports/purchase/suppliers?branchId&from&to&page&size` (`PurchaseReportController.suppliers`, `PurchaseReportService.suppliers`): one row per supplier from POSTED invoices only (`supplierId`, `supplierName`, `invoiceCount`, `taxable`, `tax`, `grandTotal`, `lastPurchaseDate`), biggest grand total first then name. Same permission `reporting.purchase.view`, same `REPORTING_RANGE_INVALID`; reads through `purchase::api` (`PurchaseHistory.supplierTotals*`). No schema change. Rules mine (Prakalya to confirm): reversed and drafts excluded, all branches unless `branchId` is given. The `/reports/purchase/suppliers` page (Hub #1138 / #1139) uses this endpoint as is.

## Built so far (04-12-2026, Purchase history, RPT-03, Hub BE #1118)
- `GET /api/v1/reports/purchase?supplierId&branchId&from&to&status&q&page&size` (`PurchaseReportController`, `PurchaseReportService`): every supplier's POSTED and REVERSED invoices, newest invoice date first, page envelope plus `totals` (`invoiceCount`, `taxable`, `tax`, `discount`, `grandTotal`, decimal text 4 dp) over the whole filtered set, not the page. `q` (2+ letters) matches document no, supplier invoice no or supplier name. `GET /api/v1/reports/purchase/items?supplierId&branchId&from&to&page&size`: per medicine `qty`, `freeQty`, `invoiceCount`, `amount` (sum of taxable line values), biggest amount first then name. Permission `reporting.purchase.view` (OWNER, BRANCH_MANAGER, INVENTORY_MANAGER, ACCOUNTANT). Reads only through `purchase::api` (`PurchaseHistory.register*` / `itemTotals*`). Nested schemas are named `PurchaseReport...`.
- Codes: REPORTING_RANGE_INVALID, REPORTING_STATUS_INVALID, REPORTING_SEARCH_TOO_SHORT (all 400). An unknown or another tenant's supplier / branch id is not an error: the result is simply empty (tenant filter and RLS).
- Rules I set myself (mine, Prakalya to confirm): same visibility as the supplier register (drafts never show, reversed listed but not in totals); all branches (no per-user branch list yet); totals exclude reversed, so `status=REVERSED` shows totals of 0; item-wise uses taxable line amounts and posted invoices only; dates filter on the invoice date. NOT built: export (separate page), charts, GST-wise breakdown, comparison periods. The Auditor (AU) role is not seeded yet, so it has no `reporting.purchase.view`; grant it in a migration when the role is created.

## Built so far (03-12-2026, Supplier transactions, RPT-03, Hub BE #1092)
- `GET /api/v1/reports/purchase/suppliers/{supplierId}/invoices?from&to&status&page&size` and `.../items?from&to&page&size` (`SupplierPurchaseController`, `SupplierPurchaseService`), permission `reporting.purchase.view` (OWNER, BRANCH_MANAGER, INVENTORY_MANAGER, ACCOUNTANT). Invoices: newest first, `summary` (posted invoices in the range: count, taxable, tax, discount, grand total), page envelope. Items: posted invoices only, grouped by medicine, biggest taxable value first. Money and quantities are decimal strings ("1050.0000", "13.000"). Reads through `party::api` (`SupplierLookup`) and `purchase::api` (`PurchaseHistory`); never touches the tables.
- Codes: REPORTING_RANGE_INVALID (400, from after to), REPORTING_STATUS_INVALID (400, not POSTED / REVERSED); an unknown supplier, a customer / doctor id and another tenant's supplier all answer PARTY_SUPPLIER_NOT_FOUND (404).
- Rules I set myself (Prakalya to confirm): drafts never show; reversed invoices are listed but not counted in totals or the item view; dates filter on the invoice date (our posting date, not the supplier's); no maximum date range yet (paging bounds the answer; REPORTING_RANGE_TOO_LARGE is unused). NOT built: branch scoping (no per-user branch list exists yet), export / print, the full `/reports/purchase` pages (supplier-wise and item-wise across suppliers).

## Purpose
Read-only reports and dashboards using SQL views/materialized views.

## Owns tables
views/materialized views only

## Public API (`reporting.api`)
/api/v1/reports/*

## Events published
—

## Allowed dependencies
all modules (read-only views)

## Error codes
REPORTING_RANGE_TOO_LARGE

## Module rules
1. Never writes business tables.
2. Large exports are async jobs producing a file in files module.
3. Always filtered by tenant and permitted branches.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
