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

## Error codes
SALES_CREDIT_LIMIT_EXCEEDED, SALES_RX_REQUIRED, SALES_ALREADY_POSTED, SALES_EDITION_REQUIRED

## Module rules
1. Posting: price → tax → compliance check → consume stock → number → save → event, all in one transaction.
2. Idempotency-Key mandatory on post.
3. Retail vs wholesale behaviour switched by edition, not by duplicated code.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
