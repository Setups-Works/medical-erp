# Module `reporting` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P3+ · **Features:** RPT-01…12

## Built so far (09-12-2026, Discount report, RPT-15 first slice, Hub BE #1264)
- `GET /api/v1/reports/discounts/items` and `/users` (`?branchId&from&to&q&page&size`; `DiscountReportController`, `DiscountReportService`): discount given by medicine (line discounts) and by the user who made the bill (bill discounts), posted invoices only, discounted rows only, biggest first. Money as 4 dp decimal text, `discountPct` = discount over value before discount, 2 dp (`0.00` when gross is 0). Permission `reporting.discount.view` (V202612091800: OWNER, BRANCH_MANAGER; the Auditor role is not seeded yet). Reads only through `sales::api` (`SalesDiscountHistory`; reporting allows `sales::api`). Codes `REPORTING_RANGE_INVALID`, `REPORTING_SEARCH_TOO_SHORT` (400); an unknown or another tenant's branch id gives an empty result. No schema change.
- Rules (mine, Prakalya to confirm): cancelled and draft invoices excluded; dates are the invoice date, inclusive; "user" is whoever created the bill (not the approver); returns are not netted off; the by-medicine view uses line discounts only, the by-user view the bill's total discount (so the two do not add up when a bill carries a bill-level discount). **Not built: by reason**, because a bill records no discount reason yet (needs a rule and a lookup list); also approval of over-limit discounts (PLT-19), export.
## Built so far (09-12-2026, Batch-wise sales and traceability, RPT-14 first slice, Hub BE #1262)
- `GET /api/v1/reports/sales/batches?branchId&from&to&q&page&size` (`BatchSalesReportController`, `BatchSalesReportService`): one row per batch (medicine + batch number, any branch, any letter case) from POSTED invoice lines with a batch: `qty`, `freeQty`, `invoiceCount`, `expiryDate`, `lastSoldOn`; latest sale first. `GET /api/v1/reports/sales/batches/recipients?itemId&batchNo&branchId&from&to&page&size`: who received one batch, one row per bill line, newest first (`customerName` empty for a nameless walk-in sale). Permission `reporting.batch.view` (V202612091700: OWNER, BRANCH_MANAGER, INVENTORY_MANAGER; the Auditor role is not seeded yet). Reads only through `sales::api` (`SalesBatchHistory`; reporting allows `sales::api`). Codes `REPORTING_RANGE_INVALID`, `REPORTING_SEARCH_TOO_SHORT`, `REPORTING_BATCH_NO_INVALID` (400); an unknown or another tenant's medicine / branch id gives an empty result. No schema change.
- Rules (mine, Prakalya to confirm): cancelled and draft invoices excluded; a batch spans branches; dates are the invoice date, inclusive; quantities are bill quantities (returns are not netted off); `q` matches batch number, medicine name or code. Empty until billing posts invoices. **Not built:** the batch stock / balance next to the sales, blocking or recalling from here (INV-20), customer phone, export, returns netted off.
## Built so far (09-12-2026, Item-wise sales, RPT-02 first slice, Hub BE #1260)
- `GET /api/v1/reports/sales/items?branchId&from&to&q&page&size` (`SalesReportController`, `SalesReportService`): one row per medicine from POSTED sales invoices only, `qty`, `freeQty`, `invoiceCount`, `taxable`, `total` (with GST), exact decimal text (4 dp), biggest taxable first. Permission `reporting.sales.view` (V202612091600: OWNER, BRANCH_MANAGER, INVENTORY_MANAGER; the Auditor role is not seeded yet). Reads only through `sales::api` (`SalesHistory`; reporting now allows `sales::api`). Codes `REPORTING_RANGE_INVALID`, `REPORTING_SEARCH_TOO_SHORT` (400); an unknown or another tenant's branch id gives an empty result. No schema change.
- Rules (mine, Prakalya to confirm): cancelled and draft invoices excluded; dates filter on the invoice date, inclusive; all branches unless `branchId`; `total` = sum of line totals (round-off is per invoice, so not included); `q` matches name or code. Empty until billing posts invoices. **Not built:** the other RPT-02 views (day / month, bill-wise, customer-wise, doctor-wise, user-wise, branch-wise), export, returns netted off, margin.
## Built so far (09-12-2026, Reports centre, RPT-13, RPT-16 partly, Hub BE #1258)
- `V202612091500__reporting_centre.sql`: platform list `report_type` (the catalogue) and personal `report_favourite`, `report_recent`, `report_saved_filter` (see DATA_MODEL.md).
- `GET /api/v1/report-centre` (`ReportCentreController`, `ReportCentreService`, `ReportCentreStore` JDBC): the reports the person may open (each by the permission it names via `PermissionChecker.has`, never a role), favourite marks, up to 8 recent, saved filters. `PUT` / `DELETE /favourites/{code}` and `POST /recent/{code}` (204, repeats are fine), `POST /saved-filters` (201) and `DELETE /saved-filters/{id}` (204). A report the person may not open is the same 404 `REPORTING_REPORT_UNKNOWN` as an unknown code.
- Saved filter rules: name 2 to 60 (400 `REPORTING_FILTER_NAME_INVALID`), search 2 to 100 (`_SEARCH_INVALID`), date range only for reports with `supports_date_range` and search only with `supports_search` (400 `REPORTING_FILTER_NOT_SUPPORTED`), from not after to (400 `REPORTING_RANGE_INVALID`), at least one thing set (400 `REPORTING_FILTER_EMPTY`), unique name per person and report, case-insensitive (409 `REPORTING_FILTER_NAME_TAKEN`), 20 per report (409 `REPORTING_FILTER_LIMIT`); someone else's filter is 404 `REPORTING_FILTER_NOT_FOUND`. Personal state, not audited (AgentGuardsTest NOT_AUDITED).
- **A new report adds its row to `report_type` in the migration that ships its screen** (code, group, label, route, permission, whether its screen reads a date range / search from `?from=&to=&q=`), and its page renders `<NoteReportOpened code="…">`. That is the report standard (RPT-16) this page can enforce today; per-report export / pagination stay each report's own job.
- Rules (mine, Prakalya to confirm): limits above; the centre is open to every signed-in person but lists only reports they may open. **Not built:** export, scheduled reports, sharing a filter, a branch in a saved filter.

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

## Built: Financial dashboard (DSH-05, Hub #1280/#1281, 11-12-2026)
- `GET /api/v1/dashboard/finance` (`finance.reports.view`: OWNER, ACCOUNTANT; V202612111000). Reads `sales::api` `SalesFinanceTotals`, `purchase::api` `PurchaseFinanceTotals`, `party::api` `OpeningBalances`; all branches, month to date, India time, before returns.
- Cash, bank, receivables, payables, expenses and net GST payable are `NOT_AVAILABLE`: no data or no confirmed set-off rule. Never net GST on sales against GST on purchases here.
