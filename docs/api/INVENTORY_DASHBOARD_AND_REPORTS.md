# Inventory dashboard and report API contract (Hub #985)

For the screens `/dashboard/inventory` (DSH-04), `/inventory/stock`, `/inventory/expiry`, `/inventory/expired`, `/inventory/low-stock`, `/inventory/valuation`, `/inventory/movements`, `/reports/stock` (RPT-04), `/reports/expiry` (RPT-05) and the Reports centre `/reports` (RPT-13, RPT-16). Owner: Nitheesh (backend), Gokul (screens), Meyyarivu (QA).

The truth is `contracts/openapi/marunthagam-api.yaml` (generated); this page says **which endpoint each screen uses**, the rules every one follows, and what is still missing. Everything in this page is built (Hub #985, #465); the proposed contract file for it was deleted when it was (contracts/AGENTS.md). Business rules marked "to confirm" or "builder's choice" are not confirmed by Prakalya or the CA.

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
| Inventory dashboard tiles | `GET /dashboard/inventory` | `inventory.dashboard.view` | `tiles[]`: `STOCK_VALUE`, `LOW_STOCK`, `NEAR_EXPIRY`, `EXPIRED` available; `DEAD_STOCK`, `PENDING_GRNS` come as `NOT_AVAILABLE` with `value: null` and a `reason`. The UI renders the reason, never a made-up zero |
| Stock overview | `GET /stock` (`q`, `branchId`, paging) | `inventory.stock.view` | `totals` block |
| Batch stock | `GET /stock/batches`, `GET /stock/items/{itemId}/batches` | `inventory.stock.view` | |
| Movements | `GET /stock/movements`, `GET /stock/items/{itemId}/movements`, `GET /stock/batches/{id}/movements` | `inventory.stock.view` | period filter, `summary` |
| Expiry dashboard and expired stock | `GET /stock/expiry?window=<n or EXPIRED>` | `inventory.stock.view` | windows cumulative; `summary` per window and EXPIRED; `actions[]` all `available=false` with a reason until returns, discounting and transfers exist |
| Low stock | `GET /stock/low-stock` | `inventory.lowstock.view` | `summary` |
| Valuation | `GET /stock/valuation?asOn=&groupBy=BRANCH\|MEDICINE` | `inventory.valuation.view` | `method` is returned; the valuation rule is unconfirmed |
| Reconciliation | `GET /stock/reconciliation`, `GET /stock/reconciliation/runs` | `inventory.reconciliation.view` | |
| Damaged, recalls | `GET /stock/damaged`, `GET /stock/batches/recalls` | `inventory.stock.view` | |
| Branch filter | `GET /stock/branches` | `inventory.stock.view` | |
| Expiry by supplier | `GET /stock/expiry/suppliers?window=&branchId=` | `inventory.stock.view` | RPT-05, for returns. One row per supplier; the row with a null `supplierId` is stock with no single supplier (see decision 3) |
| Reports centre | `GET /report-centre`, `PUT /report-centre/favourites/{code}`, `POST /report-centre/recent/{code}`, `POST` / `DELETE /report-centre/saved-filters` | permission of each report | catalogue is permission-filtered server-side (RPT-16) |
| Purchase reports | `GET /reports/purchase`, `/items`, `/suppliers`, `/suppliers/{id}/invoices`, `/suppliers/{id}/items` | purchase report permissions | RPT-03 |
| Sales, discount, batch reports | `GET /reports/sales/items`, `/reports/discounts/items`, `/users`, `/reports/sales/batches`, `/recipients` | `reporting.sales.view`, `reporting.discount.view`, `reporting.batch.view` | RPT-02, RPT-15, RPT-14 |
| File downloads | see decision 2 | export permission of the report | RPT-16 |

`/reports/stock` (RPT-04) and `/reports/expiry` (RPT-05) are **views over the stock endpoints above** (`/stock`, `/stock/batches`, `/stock/valuation`, `/stock/expiry`), not new endpoints: one source of numbers, so the dashboard tile and the report can never disagree. The dashboard `NEAR_EXPIRY` / `EXPIRED` counts must equal the `summary` entries of `GET /stock/expiry` for the same branch; QA checks this (scenario in TEST_STRATEGY).

## Contract decisions

1. **Dashboard tiles become available as their source lands, without a UI change.** `LOW_STOCK` is `AVAILABLE`: the count of medicines (per branch) that have a reorder level and are at or below it, out-of-stock ones included (the same rows as `GET /stock/low-stock` view `LOW`, summed over every branch; the tile has no branch filter). Builder's choice, Prakalya to confirm whether out of stock should be counted separately (INV-06 says "low stock / out of stock"). `DEAD_STOCK` waits for INV-13 (P5), `PENDING_GRNS` for the GRN module. Tile shape does not change: `{key, status, value, reason}`.
2. **Downloads are CSV files.**
   - **Inventory lists use content negotiation, not new URLs** (API_GUIDELINES "Reports may stream CSV/XLSX via `Accept`"): `Accept: text/csv` on `GET /stock`, `/stock/batches`, `/stock/expiry`, `/stock/expiry/suppliers`, `/stock/low-stock`, `/stock/valuation` returns every row of the filter (not one page), the same columns as the screen, filename `<report>-yyyyMMdd.csv`. The permission is the one that shows the screen (builder's choice, to confirm: no separate export permission for stock), and the download is written to the audit log (`EXPORT` on `REPORT`). The client sends `Accept: text/csv, application/json;q=0.9` so a refusal still arrives as a readable Problem; no `Accept`, `*/*` or `application/json` first stays JSON.
   - **Reports with their own `/export` URLs** (they have no list endpoint that fits): purchase (`/reports/purchase/export/invoices|items|suppliers`, `reporting.purchase.export`), sales (`/reports/sales/export/items`, `reporting.sales.export`), discounts (`/reports/discounts/export/items|users`, `reporting.discount.export`), batch sales (`/reports/sales/export/batches`, `/reports/sales/export/batches/recipients` for the recall list, `reporting.batch.export`). Same filters as the report endpoints, no paging. Each export permission is held by the roles that hold the matching view permission (builder's choice, Prakalya to confirm).
   - Every file: UTF-8 with a byte-order mark, quoted per RFC 4180, a text cell starting with `= + - @` gets a leading apostrophe, money and quantities are the exact decimal text of the API. More than `meno.reporting.export.max-rows` rows (50,000, builder's choice) is `422 REPORTING_EXPORT_TOO_LARGE` before any byte: narrow the filters.
   - **Not built:** Excel (`.xlsx`; that `Accept` is a 406), PDF (the client renders it from the JSON), and background export jobs for files over the cap (the `files` module has no job API yet).
3. **Near-expiry by supplier (RPT-05, for returns)**: `GET /stock/expiry/suppliers` groups the same cumulative window (or `EXPIRED`) by supplier. **Attribution rule (builder's choice, Prakalya to confirm):** a batch belongs to a supplier only when every inbound movement that says where it came from (`PURCHASE`, `OPENING`, `TRANSFER_IN`) is a `PURCHASE` movement whose source is a purchase invoice (`source_type` `PURCHASE_INVOICE`) of **one** supplier. A batch with opening stock, a transfer in, a purchase with no invoice link or invoices of several suppliers has no single supplier and is counted in the row with `supplierId: null`; stock is never attributed by guessing. Other inbound movements (sales return, count, adjustment) are ignored. Purchase posting does not write `PURCHASE` movements yet, so until it does (with `source_type` `PURCHASE_INVOICE`) every batch is in the "no single supplier" row.
4. **The Reports centre list is the only place a report is registered.** Adding a report means adding its catalogue row (code, group, route, permission); the screen never carries its own list.

## Open points

- Prakalya: the supplier attribution rule above (batch from more than one purchase, or opening stock); whether `LOW_STOCK` counts out-of-stock medicines separately; who may download each report (now: whoever may view it) and the 50,000-row cap.
- Unconfirmed rules already flagged on the endpoints: stock valuation basis (landed cost else purchase rate), `meno.inventory.near-expiry-days` default 90, expiry windows 30 / 60 / 90.
