# Module `fieldsales` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P7 · **Features:** MOB-02 (built), MOB-03 (built, in `payment`; this module supplies `FieldCollectorScope`), MOB-04 (not built)

## Purpose
A wholesale salesman's day: own customers, visits and the orders taken on them (`/wholesale/salesman-orders`, Hub BE #1712 / FE #1713).

## Owns tables
`salesman_login`, `field_visit` (`V202612301400`). Routes, the salesman master and each customer's salesman belong to `sales`.

## Public API (`fieldsales.api`)
None.

## Events
Publishes none. Listens to party merges (`FieldPartyEvents`): visits move to the customer that stays.

## Allowed dependencies
audit, catalog, identity, party, payment, sales, tenancy (each `::api`)

## API
`/api/v1/field-sales`: `me`, `day`, `customers/{id}` (+ `/items`, `/quote`), `item-names`, `visits` (+ `/{id}`, `/{id}/withdraw`), `team`, `logins`. Permissions `fieldsales.visit.manage`, `fieldsales.team.view`, `fieldsales.team.manage`. Limits in `meno.fieldsales`.

## Error codes
`FIELD_NOT_LINKED`, `FIELD_CUSTOMER_NOT_FOUND`, `FIELD_NO_BRANCH`, `FIELD_BRANCH_REQUIRED`, `FIELD_SEARCH_TOO_SHORT`, `FIELD_ITEM_NOT_SOLD`, `FIELD_ITEM_NO_RATE`, `FIELD_ITEM_TWICE`, `FIELD_ORDER_LINES`, `FIELD_QTY_INVALID`, `FIELD_RATE_CHANGED` (with `changes`), `FIELD_VISIT_TIME_INVALID`, `FIELD_OUTCOME_INVALID`, `FIELD_DATES_INVALID`, `FIELD_DATE_PAST`, `FIELD_VISIT_ID_USED`, `FIELD_VISIT_NOT_FOUND`, `FIELD_ORDER_ANSWERED`, `FIELD_SALESMAN_NOT_FOUND`, `FIELD_LOGIN_INVALID`, `FIELD_LOGIN_TAKEN`

## Module rules
1. The salesman always comes from the login (`FieldAccess`), never from the request. A customer who isn't theirs answers 404.
2. A visit's id is made on the phone. The same id again returns the stored visit; it never makes a second order.
3. The server prices the order. A line whose rate or scheme differs from what the customer was shown refuses the whole order.
4. An order here is a draft sales order: it moves no stock, tax or money.
5. The web client is ADR-0024 (Proposed). Collections (MOB-03) are customer receipts in `payment`; `FieldCollectorScope` says whose money a representative may take (ADR-0028).

Also follow `backend/marunthagam-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
