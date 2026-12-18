# Module `pricing` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P3, P5 · **Features:** PRC-01…09

## Purpose
Price lists, schemes (free qty, %), discount rules, price calculation engine.

## Owns tables
**Built:** `free_qty_scheme` (V202612041600, PRC-04). Planned: price_list, price_list_item, scheme (P5 trade schemes), discount_rule, price_history

## What exists (P3)
- Free quantity management (PRC-04, Hub BE #1126): `FreeQtySchemeController` → `/api/v1/free-qty-schemes` (`GET` list with `q`, `use`, `state`, paging; `GET /{id}` with ETag; `POST`; `PUT /{id}` with If-Match). `FreeQtySchemeService` (permissions `pricing.scheme.view` / `pricing.scheme.manage`, audit entity `FREE_QTY_SCHEME`, saving unchanged values is a no-op), `FreeQtySchemeStore` (JDBC), pure rules in `domain/FreeQtyRules` (quantity pattern, `freeFor`, `state`, `datesOverlap`) with unit tests. "Today" for states is the Asia/Kolkata day.
- **Builder's rules, Prakalya to confirm (Hub #1126):** a scheme is medicine + buy qty + free qty, for SALE / PURCHASE / BOTH, between dates, on or off; no per-party schemes; quantities > 0 and < 100000 with up to 3 decimals; free quantity counts whole slabs only (`floor(billed / buy) × free`, 25 under 10 + 1 = 2); no two active schemes of one medicine overlapping in use and dates (also a DB trigger); invoices and GST are not touched yet.

## Public API (`pricing.api`)
PricingEngine.price(PricingRequest) → priced lines

## Events published
—

## Allowed dependencies
Today: audit::api, catalog::api (`package-info.java`). Planned: party::api, taxation::api

## Error codes
Built: PRICING_ITEM_NOT_FOUND (404), PRICING_ITEM_INACTIVE (422), PRICING_QTY_INVALID (400), PRICING_DATES_INVALID (400), PRICING_SCHEME_OVERLAP (409, property `otherSchemeId`), PRICING_SCHEME_NOT_FOUND (404), PRICING_SEARCH_TOO_SHORT (400). Planned: PRICING_ABOVE_MRP, PRICING_DISCOUNT_LIMIT

## PRC-06 discount-cap evaluation (Hub #200, 18-12-2026)
- `POST /api/v1/pricing/discount-policy/check` requires `pricing.discount.evaluate` and evaluates existing item defaults plus category / parent-category, party / customer-group, all roles assigned to the current user, and the business cap. The smallest configured cap wins.
- Category, party and customer-group caps are editable on their existing master/details screens. `pricing.discount_caps_enabled` is a tenant setting defaulting to `false` pending Prakalya's confirmation of the cap and approval rules.
- The endpoint reports `approvalRequired`; it does not approve a discount or post a sale. POS sale posting does not exist yet, so enforcement remains incomplete. Errors: `PRICING_DISCOUNT_INVALID`, `PRICING_PARTY_NOT_FOUND`; `PRICING_ITEM_NOT_FOUND` already existed.
- Cross-module reads use `catalog::api`, `party::api`, `identity::api` and `tenancy::api`. No pricing-owned table was added; see `docs/database/DATA_MODEL.md`.

## Module rules
1. Must pass every case in contracts/test-vectors/pricing and /schemes.
2. Never price above MRP.
3. Pure functions where possible; no I/O inside the calculation.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
