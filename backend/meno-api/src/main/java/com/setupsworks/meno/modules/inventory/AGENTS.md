# Module `inventory` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P3 · **Features:** INV-01…15

## Purpose
Batches, movement ledger, stock balance, adjustments, transfers, stock count, reconciliation, alerts.

## Owns tables
batch, inventory_movement, stock_balance, stock_adjustment(+line), stock_transfer(+line), stock_count(+line)

## Public API (`inventory.api`)
StockFacade.receive/consume/reserve/available/fefoBatches

## Events published
StockLow, BatchExpiring, StockReconciliationFailed

## Allowed dependencies
catalog::api, tenancy::api

## Error codes
INVENTORY_INSUFFICIENT_STOCK, INVENTORY_BATCH_EXPIRED, INVENTORY_NEGATIVE_NOT_ALLOWED

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.

## What exists today (and what doesn't)
- **Tables built** (V202612031900, Hub BE #1122): `batch`, `inventory_movement` (insert-only: a trigger rejects UPDATE, DELETE and TRUNCATE), `stock_balance` (CHECK qty >= 0), all with RLS, tenant-leading indexes and the CHECKs listed in DATA_MODEL.md. Quantities are `numeric(18,4)`, money `numeric(18,4)`. Composite FKs keep a movement / balance in the same tenant and branch as its batch.
- **Nothing posts stock yet.** `StockFacade`, GRN, sales, returns, adjustments, transfers, counts, events and `INVENTORY_INSUFFICIENT_STOCK` / `INVENTORY_BATCH_EXPIRED` / `INVENTORY_NEGATIVE_NOT_ALLOWED` are **not built**; the tables are empty for real tenants and tests insert rows with SQL. The writer (a later PR) must insert the movement and update `stock_balance` in the same transaction as its document.
- **Read side built** (permission `inventory.stock.view`: OWNER, BRANCH_MANAGER, INVENTORY_MANAGER, PHARMACIST; module `inventory` added to `permission_module`): `GET /api/v1/stock` (per medicine over its batches, filters `q` (2+ chars), `branchId`, `view` = ALL / IN_STOCK / NEAR_EXPIRY / EXPIRED, paging size max 100 + `totals` of the whole filtered set), `GET /api/v1/stock/items/{itemId}/batches` (`branchId`, `includeEmpty`), `GET /api/v1/stock/items/{itemId}/movements` (latest first, paged). Code: `StockService` (permission + rules), `StockStore` (JDBC), `StockRules` (pure expiry / valuation rules), `InventoryProperties`. Quantities and money go out as 4-decimal strings. Error codes: `INVENTORY_ITEM_NOT_FOUND` (404, also another tenant's medicine), `INVENTORY_BRANCH_NOT_FOUND` (404, also another tenant's branch), `INVENTORY_SEARCH_TOO_SHORT` (400). The `item` and `branch` tables are read directly (name, code, existence) like `purchase` does; no `allowedDependencies` were needed.
- **Batch stock** (INV-01, Hub BE #1124, `/inventory/batches`, same permission `inventory.stock.view`): `GET /api/v1/stock/batches` lists every batch over all medicines with its medicine and branch (batch no, mfg date, expiry, MRP, PTR, purchase rate, landed cost, qty, value, status, daysToExpiry, expiryState), earliest expiry first (then medicine name, batch no, id). Filters `q` (medicine name, code or batch no, 2+ chars), `branchId`, `status` (enum `BatchStatus` = ACTIVE / BLOCKED / RECALLED, the closed list of `ck_batch_status`), `view` per batch (ALL also lists batches with 0 on hand; IN_STOCK / NEAR_EXPIRY / EXPIRED only batches with stock), paging size max 100 + `totals` (value, qty, batchCount) of the whole filtered set. `GET /api/v1/stock/branches` lists the tenant's branches (id, code, name) for the stock screens' branch filter. No schema change: read-only over the V202612031900 tables. Same error codes as above.
- **Inventory dashboard** (DSH-04, `GET /api/v1/dashboard/inventory`, `inventory.dashboard.view`): `InventoryDashboardService.tiles()` defines the six tiles. STOCK_VALUE (4-dp text), NEAR_EXPIRY and EXPIRED (counts of batches with stock, as text) are AVAILABLE over all the tenant's branches and are a true 0 for a tenant with no stock. LOW_STOCK (needs reorder levels), DEAD_STOCK (needs sales history and the no-movement days) and PENDING_GRNS (needs GRN) stay NOT_AVAILABLE with a null value and a reason.

## Rules chosen by the builder, NOT confirmed (Prakalya to confirm)
1. **Valuation (INV-10)** = per batch `round(qty x unit cost, 4)` with unit cost = `landed_cost`, else `purchase_rate` (free goods are already inside landed cost, CALCULATIONS.md section 9). That is batch-cost valuation, equal to FIFO by batch. The documented default (CALCULATIONS.md section 11: weighted average per item and branch, company setting `inventory.valuation`) is **not built**. A batch with neither cost has no value (the batch list shows `value: null`; totals count it as 0).
2. **Near expiry** = `0 <= days_left <= meno.inventory.near-expiry-days` (default 90, from CALCULATIONS.md sections 4 and 18), expired = `days_left < 0`, with `days_left = expiry_date - today` and today = the Asia/Kolkata calendar day. It is a configuration property, not a tenant / branch setting (`inventory.near_expiry_days`), because no tenant-settings facility for it exists; move it there when it does.
3. A medicine appears in the stock list once it has a batch (even with 0 on hand under ALL). `batchCount` counts batches with stock. Batches of status BLOCKED or RECALLED still count as stock (they are physically there).
4. A user's branch restriction (`user_branch`) is not applied: anyone with `inventory.stock.view` can read every branch of the tenant (the optional `branchId` only filters).
5. DB: `batch.mrp` is NOT NULL (it is part of the unique key); the unique key is the one in DATA_MODEL.md; `movement_type` / `status` lists are the closed lists of DATA_MODEL.md; the sign of `qty_change` per movement type is **not** constrained yet (only `<> 0`).

## Module rules
1. inventory_movement is insert-only (trigger).
2. consume() locks stock_balance rows FOR UPDATE in a consistent order (by batch id) to avoid deadlocks.
3. Nightly reconciliation per tenant compares ledger sum with balance.
4. No business threshold in code: the near-expiry window comes from `InventoryProperties`.
