# Inventory dashboard and report API contract (Hub #985)

For the screens `/dashboard/inventory` (DSH-04), `/inventory/stock`, `/inventory/expiry`, `/inventory/expired`, `/inventory/low-stock`, `/inventory/valuation`, `/inventory/movements`, `/reports/stock` (RPT-04), `/reports/expiry` (RPT-05) and the Reports centre `/reports` (RPT-13, RPT-16). Owner: Nitheesh (backend), Gokul (screens), Meyyarivu (QA).

The truth is `contracts/openapi/meno-api.yaml` (generated); this page says **which endpoint each screen uses**, the rules every one follows, and what is still missing. Gaps are described in `contracts/openapi/proposed/inventory-reports.yaml` and deleted there in the PR that builds them (contracts/AGENTS.md). Business rules marked "to confirm" are the builder's choice, not confirmed by Prakalya or the CA.

## Rules shared by every endpoint here

- Base `/api/v1`, tenant from the token, branch limited by the optional `branchId` query (validated against the caller's branches; another tenant's branch is 404 `INVENTORY_BRANCH_NOT_FOUND`).
- Lists use the page envelope `{items, page, size, totalItems, totalPages}` plus the endpoint's `summary` / `totals` block; `size` max 100 (API_GUIDELINES says 200 as the global ceiling; stock endpoints use the lower cap).
- Quantities and money are **decimal strings with 4 decimals**, never JSON numbers; dates `yyyy-MM-dd`; "today" is the Asia/Kolkata calendar day.
- **Nothing is hard-coded in the UI**: expiry windows come back in the response (`windows`), tile ids and statuses come from the dashboard payload, the report list from `GET /report-centre`.
- Read-only: reports never write; every endpoint needs a permission (never a role name), a missing one is 403 `COMMON_PERMISSION_DENIED`, a cross-tenant id is 404.
- Errors are Problem Details with a `code`; validation is 400 `COMMON_VALIDATION_FAILED` with `errors[]`.

## Screen to endpoint map (built today)

| Screen | Endpoint | Permission | Notes |
|---|---|---|---|
| Inventory dashboard tiles | `GET /dashboard/inventory` | `inventory.dashboard.view` | `tiles[]`: `STOCK_VALUE`, `NEAR_EXPIRY`, `EXPIRED` available; `LOW_STOCK`, `DEAD_STOCK`, `PENDING_GRNS` come as `NOT_AVAILABLE` with `value: null` and a `reason`. The UI renders the reason, never a made-up zero |
| Stock overview | `GET /stock` (`q`, `branchId`, paging) | `inventory.stock.view` | `totals` block |
| Batch stock | `GET /stock/batches`, `GET /stock/items/{itemId}/batches` | `inventory.stock.view` | |
| Movements | `GET /stock/movements`, `GET /stock/items/{itemId}/movements`, `GET /stock/batches/{id}/movements` | `inventory.stock.view` | period filter, `summary` |
| Expiry dashboard and expired stock | `GET /stock/expiry?window=<n or EXPIRED>` | `inventory.stock.view` | windows cumulative; `summary` per window and EXPIRED; `actions[]` all `available=false` with a reason until returns, discounting and transfers exist |
| Low stock | `GET /stock/low-stock` | `inventory.lowstock.view` | `summary` |
| Valuation | `GET /stock/valuation?asOn=&groupBy=BRANCH\|MEDICINE` | `inventory.valuation.view` | `method` is returned; the valuation rule is unconfirmed |
| Reconciliation | `GET /stock/reconciliation`, `GET /stock/reconciliation/runs` | `inventory.reconciliation.view` | |
| Damaged, recalls | `GET /stock/damaged`, `GET /stock/batches/recalls` | `inventory.stock.view` | |
| Branch filter | `GET /stock/branches` | `inventory.stock.view` | |
| Reports centre | `GET /report-centre`, `PUT /report-centre/favourites/{code}`, `POST /report-centre/recent/{code}`, `POST` / `DELETE /report-centre/saved-filters` | permission of each report | catalogue is permission-filtered server-side (RPT-16) |
| Purchase reports | `GET /reports/purchase`, `/items`, `/suppliers`, `/suppliers/{id}/invoices`, `/suppliers/{id}/items` | purchase report permissions | RPT-03 |

`/reports/stock` (RPT-04) and `/reports/expiry` (RPT-05) are **views over the stock endpoints above** (`/stock`, `/stock/batches`, `/stock/valuation`, `/stock/expiry`), not new endpoints: one source of numbers, so the dashboard tile and the report can never disagree. The dashboard `NEAR_EXPIRY` / `EXPIRED` counts must equal the `summary` entries of `GET /stock/expiry` for the same branch; QA checks this (scenario in TEST_STRATEGY).

## Contract decisions (new)

1. **Dashboard tiles become available as their source lands, without a UI change.** `LOW_STOCK` turns `AVAILABLE` now that INV-06 exists (value = count of medicines at or below reorder level, same rule and `branchId` as `GET /stock/low-stock` `summary`). `DEAD_STOCK` waits for INV-13 (P5), `PENDING_GRNS` for the GRN module. Tile shape does not change: `{id, status, value, reason}`.
2. **Exports use content negotiation, not new URLs** (API_GUIDELINES "Reports may stream CSV/XLSX via `Accept`"): `Accept: text/csv` or `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet` on `GET /stock`, `/stock/batches`, `/stock/valuation`, `/stock/expiry`, `/stock/low-stock` returns all rows of the filter (not one page), same columns, same permission, written to the audit log as a data export. PDF is rendered by the client from the JSON. Not built; see the proposed file.
3. **Near-expiry by supplier (RPT-05, for returns)**: `GET /stock/expiry/suppliers` groups the same cumulative window by the supplier of the purchase that brought the batch in. Proposed only; the rule for batches with several suppliers or none is open (below).
4. **The Reports centre list is the only place a report is registered.** Adding a report means adding its catalogue row (code, group, route, permission); the screen never carries its own list.

## Open points

- Prakalya: supplier attribution for expiry-return when a batch came from more than one purchase or an opening-stock import; whether `LOW_STOCK` counts out-of-stock medicines separately (INV-06 says "low stock / out of stock").
- Unconfirmed rules already flagged on the endpoints: stock valuation basis (landed cost else purchase rate), `meno.inventory.near-expiry-days` default 90, expiry windows 30 / 60 / 90.
