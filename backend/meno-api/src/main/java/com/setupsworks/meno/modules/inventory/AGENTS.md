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

## Module rules
1. inventory_movement is insert-only.
2. consume() locks stock_balance rows FOR UPDATE in a consistent order (by batch id) to avoid deadlocks.
3. Nightly reconciliation per tenant compares ledger sum with balance.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.

## What exists today (and what doesn't)
- **Built:** only the read-only Inventory dashboard (DSH-04, Hub BE #1078): `GET /api/v1/dashboard/inventory`, permission `inventory.dashboard.view` (OWNER, BRANCH_MANAGER, INVENTORY_MANAGER; V202612021400, no schema change). `InventoryDashboardService.tiles()` is the one place the six tiles (STOCK_VALUE, LOW_STOCK, NEAR_EXPIRY, EXPIRED, DEAD_STOCK, PENDING_GRNS) are defined.
- **Not built:** every table listed under "Owns tables", `StockFacade`, events and error codes. So every tile returns `status: NOT_AVAILABLE`, `value: null` and a plain-English `reason`; nothing is ever shown as 0.
- When a tile gets real data, set its `status` (e.g. AVAILABLE) and `value` as a decimal string (never a JSON number) in `tiles()`; read the near-expiry window and dead-stock days from tenant settings, not code. Both rules are still **to be confirmed** with the BA.
