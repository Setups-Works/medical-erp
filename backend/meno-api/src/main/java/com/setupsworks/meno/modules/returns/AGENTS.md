# Module `returns` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P4 · **Features:** RET-01…06

## Purpose
Sales returns, purchase returns, expiry/breakage returns and claims, credit/debit notes.

## Owns tables
Built (V202612080900): `purchase_return` + `purchase_return_line` (RLS, status DRAFT|POSTED|CANCELLED, reason from lookup list `purchase_return_reason`, batch-wise lines).
Planned: sales_return(+line), expiry_return(+line), credit_note, debit_note

## Public API (`returns.api`)
ReturnsFacade

## Events published
ReturnPosted

## Allowed dependencies
sales::api, purchase::api, inventory::api, taxation::api, party::api, tenancy::api

## Error codes
RETURNS_QTY_EXCEEDS_SOLD, RETURNS_WINDOW_EXPIRED (planned)
Built: RETURNS_SEARCH_TOO_SHORT, RETURNS_DATE_RANGE_INVALID, RETURNS_STATUS_INVALID, RETURNS_REASON_INVALID, RETURNS_PURCHASE_RETURN_NOT_FOUND

## Built so far (Supplier returns history, RET-03, Hub BE #1190 / FE #1191)
Read side only: `GET /api/v1/purchase-returns` (filters status, supplierId, branchId, reason, q, from, to; paging), `/options`, `/{id}` (ETag); permission `returns.purchase.view` (OWNER, BRANCH_MANAGER, INVENTORY_MANAGER). Nothing creates or posts a return yet: that is the Purchase return page (stock OUT, debit note, number series, audit). Rules chosen by the builder, Prakalya to confirm: the five reasons (expired, breakage, short-dated, wrong item, rate difference), one branch and supplier per return, optional purchase invoice, a line names its batch (one line per batch), amounts are a snapshot, a posted return is never edited.

## Module rules
1. Cannot return more than sold/purchased minus previous returns.
2. Returned stock goes back to saleable only if not expired/damaged.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
