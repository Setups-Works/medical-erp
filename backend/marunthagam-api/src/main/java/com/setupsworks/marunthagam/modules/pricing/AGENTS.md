# Module `pricing` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P3, P5 · **Features:** PRC-01…09

## Purpose
Price lists, schemes (free qty, %), discount rules, price calculation engine.

## Request flow (31-12-2026)
All 28 endpoints use the DTO, mapper and JPA flow (`docs/api/ENDPOINT_CHANGES.md`); `RequestFlowTest.MOVED` holds the six
resources to it. The permission is `@RequiresPermission` on each endpoint, so services check none (`OfferService` only asks
whether to show an offer as editable). Refusals several services share are in `PricingErrors`, what both kinds of scheme share
in `SchemeSearch`.
- Names of medicines, categories, manufacturers and customers come from `PricingNameRepository` (read-only native queries:
  those tables belong to catalog and party). Lists sorted or searched by such a name are native queries that return entities.
- `SavedOffer` is the row, `OfferRules.Offer` what the arithmetic uses; `OfferReader` puts an offer and its targets together.
- `OfferMergeListener` runs inside a medicine or customer merge that is still at work: its queries never clear the
  persistence context.
- `price_list_item` has no id of its own (key: list + medicine). `setRate` locks the list first, so two people adding the same
  medicine at once take turns.

## Owns tables
**Built:** `free_qty_scheme` (V202612041600, PRC-04). `trade_scheme` (V202612183400, PRC-05 / PRC-10 / WHS-08). Planned: price_list, price_list_item, discount_rule, price_history

## What exists (P3)
- Free quantity management (PRC-04, Hub BE #1126): `FreeQtySchemeController` → `/api/v1/free-qty-schemes` (`GET` list with `q`, `use`, `state`, paging; `GET /{id}` with ETag; `POST`; `PUT /{id}` with If-Match). `FreeQtySchemeService` (audit entity `FREE_QTY_SCHEME`, saving unchanged values is a no-op), `FreeQtySchemeRepository`, pure rules in `domain/FreeQtyRules` (quantity pattern, `freeFor`, `state`, `datesOverlap`) with unit tests. "Today" for states is the Asia/Kolkata day.
- **Builder's rules, Prakalya to confirm (Hub #1126):** a scheme is medicine + buy qty + free qty, for SALE / PURCHASE / BOTH, between dates, on or off; no per-party schemes; quantities > 0 and < 100000 with up to 3 decimals; free quantity counts whole slabs only (`floor(billed / buy) × free`, 25 under 10 + 1 = 2); no two active schemes of one medicine overlapping in use and dates (also a DB trigger); invoices and GST are not touched yet.

## What exists (P5): trade schemes (Hub BE #1338 / FE #1339)
- `/wholesale/schemes`: `TradeSchemeController` → `/api/v1/trade-schemes` (`GET` list with `q`, `kind`, `state`, `partyId`, paging; `GET /{id}` with ETag; `POST`; `PUT /{id}` with If-Match; `POST /evaluate`). `TradeSchemeService` (permissions `pricing.scheme.view` / `.manage`, audit entity `TRADE_SCHEME`, unchanged saves are no-ops), `TradeSchemeRepository`, pure rules in `domain/TradeSchemeRules` with unit tests. Kind, medicine and retailer are fixed once saved.
- Kinds: `ITEM_PERCENT` (scheme % on a medicine), `VALUE_PERCENT` (spend X, get Y %), `VALUE_FREE_GOODS` (spend X, get a free medicine, once per bill).
- **Builder's rules, Prakalya to confirm (Hub #1338):** a retailer-wise scheme replaces the general one (most specific wins: retailer + medicine, retailer, medicine, general); within it the highest spend threshold reached wins; spend is the line value before scheme discounts and GST that the caller passes; no two active schemes of one kind, medicine, retailer and threshold overlap in dates; scheme % and the bill's value % are reported separately and combine with the retailer's trade and cash discount in the order of `pricing.discount_order`. `evaluate` returns that order and the retailer's own defaults (`party::api PartyDiscounts`); it needs `pricing.scheme.view` and saves nothing. Sales / wholesale billing does not call it yet; when it does, snapshot the chosen scheme onto the line and mirror the selection in `packages/billing-engine` with vectors first.
- Error codes: PRICING_SCHEME_NAME_INVALID, PRICING_DISCOUNT_INVALID, PRICING_AMOUNT_INVALID, PRICING_SCHEME_SHAPE_INVALID (400), PRICING_PARTY_NOT_FOUND (404), PRICING_PARTY_INACTIVE (422); PRICING_SCHEME_OVERLAP, PRICING_QTY_INVALID, PRICING_DATES_INVALID are shared with free quantity.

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

Also follow `backend/marunthagam-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.

## What exists (P5): price lists (PRC-02, `/wholesale/price-lists`)
- `price_list` / `price_list_item` (V202612211300). `/api/v1/price-lists` (+ `/{id}`, `/{id}/items`, `/{id}/items/{itemId}`), permissions `pricing.pricelist.view` / `.manage`, audit entity `PRICE_LIST`. Rates before GST, above zero, up to 4 dp; a list is switched off, never deleted. Implements `party.api.PriceLists` and `pricing.api.PriceListRates`.
- A customer group may default to a list; a new sales order starts each line at that rate (it can be changed). Builder's choice: no dated or quantity-break rates yet (PRC-03).

## What exists (P5): distributor pricing (PRC-03 margin rules, PRC-11 company discounts, `/wholesale/pricing`, 22-12-2026)
- `V202612222900`: `price_rule`, `company_discount_rule` (DATA_MODEL.md), permissions `pricing.rule.view|manage` (OWNER, BRANCH_MANAGER; ACCOUNTANT view). `/api/v1/price-rules` and `/api/v1/company-discounts` (`PricingRuleController`, `PricingRuleService`, `PriceRuleRepository`, `CompanyDiscountRepository`, pure maths in `domain/PriceRuleMaths`): list (status, price list), add, `PUT /{id}` under If-Match (kind / percent / active; the list and scope can't change), never deleted. Audit entities `PRICE_RULE`, `COMPANY_DISCOUNT`.
- A margin rule gives a price list a rate for a medicine that has no explicit rate on it: MRP less a percent (PTR = MRP - 20%) or cost plus a percent, 4 decimals half up, never above the MRP; the most specific active rule wins (ITEM, then MANUFACTURER, then ALL), a rule whose MRP or cost is missing is skipped; an explicit `price_list_item` rate always wins. A company discount is a percent for a manufacturer's medicines, for every customer or for the customers on one price list, between dates; the list's own beats the general one; two active ones of a manufacturer and list may not overlap (409 PRICING_COMPANY_DISCOUNT_OVERLAP). Builder's rules, confidence C.
- `pricing.api.PriceRules` (`ruleRate`, `companyDiscountPct`) is what callers use; pricing cannot read stock, so the caller supplies the MRP and cost (`inventory.api.ItemRateFacts`: the latest non-recalled batch) and the manufacturer (`catalog.api.CatalogFacade.manufacturerOf`). `sales.service.DistributorRateService` composes it all: `GET /api/v1/pricing/rate-check?customerId&itemId` (`pricing.rule.view`) and the sales order's `GET /sales-orders/customer-terms/{id}/rate` (now also `companyDiscountPct` and `source`), so the new-order screen fills each line's rate and default discount. Not built: quantity-break or dated rates, per-customer (not per-level) discounts, applying a rule to a posted document.

## What exists (P7): offers and coupons (PRC-15, CRM-05, `/crm/offers`, 23-12-2026)
- `V202612301600`: `offer`, `offer_target`, `offer_use`. `/api/v1/offers` (`OfferController`, `OfferService`, `SavedOfferRepository`); permissions `pricing.offer.view|manage`. Offers are switched off, never deleted; the kind can't change. Someone who doesn't work at every branch keeps only their own branches' offers.
- `pricing.api.Offers`: `evaluate` (called for every counter quote and bill) and `record` (inside the bill's transaction; locks the offers and checks the limits again). The maths is pure in `domain/OfferRules`; the order is in CALCULATIONS.md section 23.
- `pricing.api.CustomerSegments` is implemented by crm, so pricing never reads crm tables.

## Flash sales (CRM-09, on `/crm/vouchers`)
An offer of kind `FLASH`: benefit `PRICE`, a price a pack on each target, one stretch of time (`OfferRules.state(Offer, LocalDateTime)`). `OfferRules.apply` takes it before the others. `GET /offers` leaves them out unless `flash=true`; usage includes them.
