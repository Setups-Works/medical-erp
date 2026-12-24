# trade module
Online ordering between two businesses on Marunthagam (MKT-03, `/wholesale/distributor-orders`). A retailer's purchase order arrives as a draft sales order at the distributor.

**Two businesses, one rule: each side is read and written as itself.**
- `DistributorGateway` and `OtherBusiness` are the only code that runs as another tenant, only over an ACTIVE `trade_connection` of the signed-in retailer, with no user and no web request (nothing about the person may reach the other audit trail).
- Never call them inside a transaction: RLS takes the tenant when the connection is opened. That is why `TradeOrderService` and `TradeConnectionService.join` use `TransactionTemplate`, not `@Transactional`.
- Errors inside the other business are logged by code and shown only as "can't take online orders just now". Never return its cost, margin, MRP, other customers or credit.
- `join` is the one RLS bypass: it finds an invite by the hash of a code only the invited retailer was given.

**Order steps** (each repeatable): purchase order + `trade_order` WAITING → issue (may wait for approval) → sales order there, keyed by the trade order id, and SENT in the same transaction. `send` retries; prices must still match. `TradeOrderEvents` brings the answer back and stops a sent purchase order from being cancelled on its own page.

**Prices**: `sales::api` `RetailerOrdering`. Rate from the customer's price list or margin rule; no rate, no online order. Discount = the highest single one of item scheme, company discount and the customer's own, capped at the customer's maximum. Free goods from the free-quantity scheme. Bill-value schemes are shown as text and settled on the invoice. The purchase order carries the net rate, so its total can differ from the sales order by a fraction of a paisa per unit. These choices are the builder's (no statutory rule involved).

**Stock** = sellable less reserved. Ordering more than is there is allowed; the distributor decides. `show_stock_qty` false hides the number.

**HSN / GST**: each business keeps its own. A match says when they differ; a medicine added from a distributor takes its HSN, and its schedule stays empty until a pharmacist sets it.

Config: `meno.trade.invite-days` (7), `max-lines` (200), `search-limit` (20). Permissions: `trade.connection.manage`; ordering uses `purchase.order.view` / `purchase.order.manage`.

## Distributor marketplace (PUR-18, `/purchase/marketplace`)
- `MarketplaceService` compares live distributors (`DistributorGateway`) with `purchase::api` `SupplierOffers` (price lists and rate contracts) and places one order per distributor. It is not `@Transactional`: the gateway must run outside a transaction, and one distributor's failure must not undo another's order.
- Offer keys: `Marunthagam:<link>:<their item>`, `LIST:<offer>:<supplier>`, `CONTRACT:<supplier>`. A linked supplier's list and contract are hidden: live wins.
- All prices are checked before the first order (409 `TRADE_RATE_CHANGED`). Each order's key is derived from the request key and the distributor, so repeating a request, even with only the failed lines, never orders twice.
- `domain/OfferRank` ranks: orderable, not short of stock, lowest cost per pack received, name. The web mock copies it.

## Retailer portal (WHS-10, `/portal`)
- For a customer who does not use Marunthagam, so never a Marunthagam user, role or JWT. `PortalAccessService` owns access and sessions, `PortalOrderService` the ordering. `/api/v1/public/portal/**` is `permitAll`: **every endpoint except the link, sign-in and sign-out calls `PortalAccessService.require` first**, which finds the business and customer from the session cookie. Never read either from a request.
- Staff with `trade.connection.manage` give access (`/api/v1/portal-accesses`): a shop code and a one-time link, shown once. The retailer sets a password with it. A forgotten password is a new link; using it signs out every other session. There is no email or SMS step.
- Link and session tokens are stored as SHA-256 hashes, the password as bcrypt. Cookie `meno_portal`: HttpOnly, SameSite=Strict, path `/api/v1/public/portal`. An ended access or inactive customer stops at the next request.
- Prices, quote and stock reuse `DistributorGateway` and `RetailerOrdering`, so the portal and Marunthagam-to-Marunthagam orders can't disagree. An order arrives as a DRAFT sales order with source `PORTAL` and no user; staff can't pick that source. The idempotency key is derived from the access and the request key.
- Config: `meno.trade.portal.*`, rate-limit rules `portal-sign-in`, `portal-link-view`, `portal-link-use`.
