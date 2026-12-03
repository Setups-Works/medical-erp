# Module `party` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P2 · **Features:** PTY-01…10

## Built so far (26-11-2026)
- GSTIN fetch (PTY-15, `docs/product/GSTIN_FETCH.md`): `GET /api/v1/gstin-verifications/{gstin}`, `GstinVerificationService` (§4 checks first via `common/gst/Gstin`, 24 h cache, per-tenant limit, log line as audit until the audit module) → `integrations.api.GstinVerifier`. Permission `party.supplier.create` or `party.customer.create` or `tenancy.onboarding.manage`. Allowed deps now `integrations::api`, `tenancy::api`.
- Codes: PARTY_GSTIN_INVALID (422, `failedCheck` FORMAT/STATE/PAN/CHECK_CHARACTER), PARTY_GSTIN_NOT_FOUND (404), PARTY_GSTIN_RATE_LIMITED (429), PARTY_GSTIN_SERVICE_UNAVAILABLE (503).

## Built so far (P2, Supplier list, Hub BE #1062, 01-12-2026)
- Supplier list (PTY-01): `GET /api/v1/suppliers?q&active&page&size` (`SupplierController`, `SupplierListService`, `SupplierQueries` JDBC). Permission `party.supplier.view` (OWNER, BRANCH_MANAGER, INVENTORY_MANAGER, ACCOUNTANT; BILLING_OPERATOR and PHARMACIST do not have it). Page envelope `items, page, size, totalItems, totalPages` (default size 25, max 200); `q` 2+ characters over name, code, GSTIN, phone (names starting with q first), `active` omitted = all; sorted by name. Only `party_type = 'SUPPLIER'`.
- Owns tables now: `party` (V202612012200, minimal core; see DATA_MODEL.md). **Nothing creates suppliers yet** (Add supplier page, P6); `party_contact`, `party_address`, `party_licence`, `party_bank_account`, credit terms do not exist, so the drug-licence status column, bank and contacts are not built.
- New code: PARTY_SEARCH_TOO_SHORT (400).
- Rules I set myself (Kamesh / Prakalya to confirm): list shows active and inactive suppliers unless `active` is sent; q minimum 2 characters (as the Medicine list); one supplier name per tenant and type (ignoring case and spacing), one GSTIN per tenant and type, one code per tenant across types; a customer may share a supplier's name or GSTIN (a firm can be both).

## Built so far (P2, Supplier details, Hub BE #1064, 02-12-2026)
- Supplier details (PTY-01): `GET /api/v1/suppliers/{id}` (`SupplierController`, `SupplierDetailService`, `SupplierQueries.findById`), permission `party.supplier.view`. Returns `SupplierDetail`: id, code, name, printName, gstin, stateCode, stateName, phone, creditDays, active, createdAt, updatedAt, version (party type is not exposed). `ETag` = version. `stateName` comes from `tenancy.api.TenantFacade.stateName(code)` (added; finds a state even if it is no longer in force, so a saved supplier keeps its state name).
- New code: PARTY_SUPPLIER_NOT_FOUND (404): unknown id, a customer / doctor / retailer id, and another tenant's supplier all answer it. A non-UUID id is 400.
- No schema change, no new permission. Read-only.
- NOT built, and why: edit / write endpoints (the Add supplier page, P6, owns creating and changing suppliers); contacts, addresses, drug / food licences, bank accounts, TDS, credit limit and opening balance (their tables do not exist yet); audit history (nothing writes to `party` yet, so there is nothing to show); PAN or other GSTIN-derived fields (no confirmed rule); outstanding balance and purchase history (accounting / purchase modules).
## Built so far (P2, Customer list, Hub BE #1066, 02-12-2026)
- Customer list (PTY-02 / PTY-03): `GET /api/v1/customers?q&type&active&page&size` (`CustomerController`, `CustomerListService`, `CustomerQueries` JDBC), same envelope, search and ordering as the supplier list. Permission `party.customer.view` (V202612012300: OWNER, BRANCH_MANAGER, PHARMACIST, BILLING_OPERATOR, ACCOUNTANT; the inventory manager does not have it). Shows `CUSTOMER` and `RETAILER` rows together; `type` (CUSTOMER or RETAILER, any case) narrows it, anything else is PARTY_TYPE_INVALID (400). Suppliers and doctors never show.
- **Gaps against the feature rows:** the retail customer's address, age / gender, allergies note and the retailer's DL numbers + expiry, credit limit, price list, route and salesman need columns / tables that do not exist yet (`party_address`, `party_licence`, credit terms, patient fields); they come with Add customer (P6) and Customer details (P2). The list shows what `party` holds today. Nothing creates customers yet.
- Wholesale manager (WM) has no seeded role, so the permission is not granted to it; a tenant can grant `party.customer.view` to a custom role.
- New code: PARTY_TYPE_INVALID (400).

## Built so far (P2, Customer details, Hub BE #1072, 02-12-2026)
- Customer details (PTY-02): `GET /api/v1/customers/{id}` (`CustomerController`, `CustomerDetailService`, `CustomerQueries.findById`), permission `party.customer.view`. Returns `CustomerDetail`: id, type (CUSTOMER or RETAILER), code, name, printName, gstin, stateCode, stateName, phone, creditDays, active, createdAt, updatedAt, version. `ETag` = version; `stateName` from `TenantFacade.stateName`.
- New code: PARTY_CUSTOMER_NOT_FOUND (404): unknown id, a supplier / doctor id and another tenant's customer all answer it. A non-UUID id is 400.
- No schema change, no new permission. Read-only.
- NOT built (needs columns / tables that don't exist, and Prakalya's rules): address, age / gender, allergies note (patient details, handle with care), retailer DL numbers and expiry, credit limit, price list, route, salesman, sales history and outstanding, audit history, edit. They come with Add customer (P6).

## Purpose
Suppliers, customers, retailers, doctors; GST/DL details; credit terms; opening balances.

## Owns tables
party, party_contact, party_address, credit_terms

## Public API (`party.api`)
PartyFacade.find(id), creditStatus(id), snapshot(id)

## Events published
PartyChanged

## Allowed dependencies
tenancy::api

## Error codes
PARTY_INVALID_GSTIN, PARTY_DL_EXPIRED, PARTY_DUPLICATE

## Module rules
1. Validate GSTIN format + checksum + state code.
2. Credit status = limit − outstanding (from payment/accounting read model).

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.

## Built so far (P3, Supplier transactions, Hub BE #1092, 03-12-2026)
- `party.api.SupplierLookup` (read-only: `find(tenantId, id)` → id, code, name, GSTIN, active; empty for a customer, doctor, unknown or another tenant's id), implemented by `SupplierLookupService` over `SupplierQueries`; `party/api` is now a named interface. Reporting uses it for the purchase register (`/api/v1/reports/purchase/suppliers/{id}/…`); no new endpoint, table or permission in this module.

## Supplier import
`service/SupplierImportHandler` is the `suppliers` type of the Import centre (PLT-16); it creates suppliers through `SupplierCreateService` (audit `SUPPLIER`), the one create path the Add supplier page (P6) will share. Field rules live in `domain/SupplierFieldRules` (mirror of the `party` constraints). party depends on `imports::api` and `audit::api`.
