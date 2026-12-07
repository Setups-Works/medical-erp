# Module `returns` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P4 · **Features:** RET-01…06

## Purpose
Sales returns, purchase returns, expiry/breakage returns and claims, credit/debit notes.

## Owns tables
Built (V202612080900): `purchase_return` + `purchase_return_line` (RLS, status DRAFT|POSTED|CANCELLED, reason from lookup list `purchase_return_reason`, batch-wise lines).
Built (V202612081000): `supplier_claim` + `supplier_claim_line` (RLS, status OPEN|SUBMITTED|SETTLED|REJECTED|CANCELLED, type from lookup list `supplier_claim_type`).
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
Supplier claims: RETURNS_CLAIM_NOT_FOUND, _TYPE_INVALID, _LINES_REQUIRED, _TOO_MANY_LINES, _QTY_INVALID, _RATE_INVALID, _BATCH_INVALID, _EXPIRY_REQUIRED, _NOTES_INVALID, _DUPLICATE_BATCH, _ITEM_NOT_FOUND, _ITEM_INACTIVE, _SUPPLIER_INACTIVE, _BRANCH_REQUIRED, _BRANCH_INVALID, _NO_BRANCH, _NO_FINANCIAL_YEAR, _NOT_SUBMITTABLE, _NOT_CANCELLABLE, _NOT_ANSWERABLE, _CREDIT_NO_INVALID, _CREDIT_DATE_INVALID, _CREDIT_AMOUNT_INVALID, _REASON_INVALID

## Built so far (Supplier returns history, RET-03, Hub BE #1190 / FE #1191)
Read side only: `GET /api/v1/purchase-returns` (filters status, supplierId, branchId, reason, q, from, to; paging), `/options`, `/{id}` (ETag); permission `returns.purchase.view` (OWNER, BRANCH_MANAGER, INVENTORY_MANAGER). Drafts are written by the section below; nothing posts one yet (stock OUT, debit note). Rules chosen by the builder, Prakalya to confirm: the five reasons (expired, breakage, short-dated, wrong item, rate difference), one branch and supplier per return, optional purchase invoice, a line names its batch (one line per batch), amounts are a snapshot, a posted return is never edited.

## Built: draft purchase returns (RET-03, `/purchase/returns/new`, Hub BE #1198 / FE #1199)
- `POST /api/v1/purchase-returns` (`Idempotency-Key`, number from the branch's `PR` series) and `POST /{id}/cancel` (`If-Match`, reason); `/options` also returns the person's branches and the limits. Permission `returns.purchase.manage` (OWNER, BRANCH_MANAGER, INVENTORY_MANAGER, V202612081600). Audit entity `PURCHASE_RETURN`. Batches are read through `inventory.api.BatchLookup`.
- **A draft is a record only:** no `inventory_movement`, no debit note, no GST (tax columns 0, total = quantity x rate). NOT built: posting, debit note, voucher, editing a draft, naming a purchase invoice, `?type=expiry|damage`.
- Codes: RETURNS_LINES_REQUIRED, _TOO_MANY_LINES, _BATCH_REQUIRED, _BATCH_NOT_FOUND, _DUPLICATE_BATCH, _BATCH_OTHER_BRANCH, _QTY_INVALID, _QTY_EXCEEDS_STOCK, _RATE_INVALID, _NOTES_INVALID, _SUPPLIER_INACTIVE, _BRANCH_REQUIRED, _BRANCH_INVALID, _NO_BRANCH, _NO_FINANCIAL_YEAR, _NOT_CANCELLABLE, _CANCEL_REASON_INVALID.
- **Rules chosen by the builder, Prakalya to confirm:** rate typed per unit before GST, above 0; any batch of the branch may be picked (batches carry no supplier), expired ones included; quantity at most what the batch has on hand now, and drafts reserve nothing; one line per batch; at most 200 lines (`meno.returns.purchase.max-lines`); date is today; only a draft can be cancelled.

## Built: Purchase debit notes, read side (RET-03, Hub BE #1200 / FE #1201)
`GET /api/v1/purchase-debit-notes` (status, supplierId, q, from, to; paging), `/options`, `/{id}` (ETag); permission `returns.debitnote.view` (OWNER, ACCOUNTANT); table `purchase_debit_note` (V202612081800). Codes: RETURNS_DEBIT_NOTE_NOT_FOUND. Nothing raises a note yet: that needs a posted purchase return, the R-08 sign-off and the supplier ledger. Rules chosen by the builder, Prakalya to confirm: statuses DRAFT, POSTED, CANCELLED; one branch and supplier per note; an optional purchase return of the same branch and supplier; header amounts only, stored and never recomputed; a search of 2+ letters matches the number or supplier name.

## Built: Supplier claims (RET-04, Hub BE #1192 / FE #1193)
`/api/v1/supplier-claims`: GET list (status, supplierId, branchId, type, q, from, to; paging), `/options`, `/{id}` (ETag); POST create (`Idempotency-Key`, number from series `SUPPLIER_CLAIM`), `/{id}/submit`, `/settle`, `/reject`, `/cancel` (`If-Match`). Permissions `returns.claim.view` / `returns.claim.manage`. A claim is a record: no stock out, no voucher (the Purchase return page and ledger are unbuilt). Rules chosen by the builder, Prakalya to confirm: OPEN to SUBMITTED to SETTLED or REJECTED, OPEN to CANCELLED, a claim that left OPEN is never edited; types Expiry and Breakage (lookup list); claim date is today; supplier must be active, medicine active (discontinued allowed); one line per medicine + batch + expiry; batch and rate are typed, not read from stock (batches carry no supplier); the credit may differ from the amount claimed; credit note date between the claim date and today; 200 lines at most (`meno.returns.claim.max-lines`).

## Module rules
1. Cannot return more than sold/purchased minus previous returns.
2. Returned stock goes back to saleable only if not expired/damaged.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
