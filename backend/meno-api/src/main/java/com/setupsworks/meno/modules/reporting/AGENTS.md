# Module `reporting` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P3+ · **Features:** RPT-01…12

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
