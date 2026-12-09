# Module `returns` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P4 · **Features:** RET-01…06

## Purpose
Sales returns, purchase returns, expiry/breakage returns and claims, credit/debit notes.

## Owns tables
Built (V202612080900): `purchase_return` + `purchase_return_line` (RLS, status DRAFT|POSTED|CANCELLED, reason from lookup list `purchase_return_reason`, batch-wise lines).
Built (V202612081000): `supplier_claim` + `supplier_claim_line` (RLS, status OPEN|SUBMITTED|SETTLED|REJECTED|CANCELLED, type from lookup list `supplier_claim_type`).
Built (V202612082200): `sales_return` + `sales_return_line` (RLS, status DRAFT|POSTED|CANCELLED, reason from lookup list `sales_return_reason`, per-line restock mark).
Built (V202612082400): `sales_credit_note` (RLS, status DRAFT|POSTED|CANCELLED, settlement from lookup list `credit_note_settle_mode`, nullable until posted).
Planned: expiry_return(+line)

## Public API (`returns.api`)
ReturnsFacade

## Events published
ReturnPosted

## Allowed dependencies
sales::api, purchase::api, inventory::api, taxation::api, party::api, tenancy::api

## Error codes
RETURNS_QTY_EXCEEDS_SOLD, RETURNS_WINDOW_EXPIRED (planned)
Built: RETURNS_SEARCH_TOO_SHORT, RETURNS_DATE_RANGE_INVALID, RETURNS_STATUS_INVALID, RETURNS_REASON_INVALID, RETURNS_PURCHASE_RETURN_NOT_FOUND
Sales returns (read side): RETURNS_SALES_SEARCH_TOO_SHORT, RETURNS_SALES_STATUS_INVALID, RETURNS_SALES_REASON_INVALID, RETURNS_SALES_DATE_RANGE_INVALID, RETURNS_SALES_BRANCH_NOT_FOUND, RETURNS_SALES_CUSTOMER_NOT_FOUND, RETURNS_SALES_RETURN_NOT_FOUND
Sales credit notes (read side): RETURNS_CREDIT_NOTE_SEARCH_TOO_SHORT, RETURNS_CREDIT_NOTE_STATUS_INVALID, RETURNS_CREDIT_NOTE_SETTLE_MODE_INVALID, RETURNS_CREDIT_NOTE_DATE_RANGE_INVALID, RETURNS_CREDIT_NOTE_BRANCH_NOT_FOUND, RETURNS_CREDIT_NOTE_CUSTOMER_NOT_FOUND, RETURNS_CREDIT_NOTE_NOT_FOUND
Supplier claims: RETURNS_CLAIM_NOT_FOUND, _TYPE_INVALID, _LINES_REQUIRED, _TOO_MANY_LINES, _QTY_INVALID, _RATE_INVALID, _BATCH_INVALID, _EXPIRY_REQUIRED, _NOTES_INVALID, _DUPLICATE_BATCH, _ITEM_NOT_FOUND, _ITEM_INACTIVE, _SUPPLIER_INACTIVE, _BRANCH_REQUIRED, _BRANCH_INVALID, _NO_BRANCH, _NO_FINANCIAL_YEAR, _NOT_SUBMITTABLE, _NOT_CANCELLABLE, _NOT_ANSWERABLE, _CREDIT_NO_INVALID, _CREDIT_DATE_INVALID, _CREDIT_AMOUNT_INVALID, _REASON_INVALID

## Built so far (Supplier returns history, RET-03, Hub BE #1190 / FE #1191)
Read side only: `GET /api/v1/purchase-returns` (filters status, supplierId, branchId, reason, q, from, to; paging), `/options`, `/{id}` (ETag); permission `returns.purchase.view` (OWNER, BRANCH_MANAGER, INVENTORY_MANAGER). Drafts are written by the section below; nothing posts one yet (stock OUT, debit note). Rules chosen by the builder, Prakalya to confirm: the five reasons (expired, breakage, short-dated, wrong item, rate difference), one branch and supplier per return, optional purchase invoice, a line names its batch (one line per batch), amounts are a snapshot, a posted return is never edited.

## Built: draft purchase returns (RET-03, `/purchase/returns/new`, Hub BE #1198 / FE #1199)

The J. Returns management row **Create purchase return** (`/purchase/returns/new`, RET-03, Hub BE #1224 / FE #1225) is this same screen (same route and feature): nothing more to build for the entry page. The `?type=expiry|damage` variants are separate rows (RET-04) and posting stays unbuilt.
- `POST /api/v1/purchase-returns` (`Idempotency-Key`, number from the branch's `PR` series) and `POST /{id}/cancel` (`If-Match`, reason); `/options` also returns the person's branches and the limits. Permission `returns.purchase.manage` (OWNER, BRANCH_MANAGER, INVENTORY_MANAGER, V202612081600). Audit entity `PURCHASE_RETURN`. Batches are read through `inventory.api.BatchLookup`.
- **A draft is a record only:** no `inventory_movement`, no debit note, no GST (tax columns 0, total = quantity x rate). NOT built: posting, debit note, voucher, editing a draft, naming a purchase invoice, the `damage` variant.
- **Expiry return (RET-04, `/purchase/returns/new?type=expiry`, Hub BE #1226 / FE #1227):** a front-end variant of the same endpoint, no change to `POST /purchase-returns`. The form locks the reason to the `EXPIRED` option and picks batches from `GET /api/v1/stock/batches/pick?expiredOnly=true` (inventory module). Chosen: the server is NOT made stricter, so the API still accepts any reason and any batch of the branch (expired or not) on this endpoint; the restriction lives in the form only (Prakalya to confirm whether the API must refuse a non-expired batch under reason EXPIRED, or an expired batch under another reason). Claim tracking until the credit note arrives is the Supplier claims page.
- **Damage return (RET-04, MKT-04, `/purchase/returns/new?type=damage`, Hub BE #1228 / FE #1229):** another entry in the web `RETURN_MODES` table; reason locked to `BREAKAGE` (found by code from `/options`), any batch of the branch with stock is offered (no `expiredOnly`). No backend change. Rules chosen by the builder, Prakalya to confirm: the form restricts, the API does not. NOT built: the separate damaged / dump stock bucket (MKT-04: needs a stock bucket in inventory), posting, debit note.
- Codes: RETURNS_LINES_REQUIRED, _TOO_MANY_LINES, _BATCH_REQUIRED, _BATCH_NOT_FOUND, _DUPLICATE_BATCH, _BATCH_OTHER_BRANCH, _QTY_INVALID, _QTY_EXCEEDS_STOCK, _RATE_INVALID, _NOTES_INVALID, _SUPPLIER_INACTIVE, _BRANCH_REQUIRED, _BRANCH_INVALID, _NO_BRANCH, _NO_FINANCIAL_YEAR, _NOT_CANCELLABLE, _CANCEL_REASON_INVALID.
- **Rules chosen by the builder, Prakalya to confirm:** rate typed per unit before GST, above 0; any batch of the branch may be picked (batches carry no supplier), expired ones included; quantity at most what the batch has on hand now, and drafts reserve nothing; one line per batch; at most 200 lines (`meno.returns.purchase.max-lines`); date is today; only a draft can be cancelled.

## Built: Purchase debit notes, read side (RET-03, Hub BE #1200 / FE #1201)
`GET /api/v1/purchase-debit-notes` (status, supplierId, q, from, to; paging), `/options`, `/{id}` (ETag); permission `returns.debitnote.view` (OWNER, ACCOUNTANT); table `purchase_debit_note` (V202612081800). Codes: RETURNS_DEBIT_NOTE_NOT_FOUND. Nothing raises a note yet: that needs a posted purchase return, the R-08 sign-off and the supplier ledger. Rules chosen by the builder, Prakalya to confirm: statuses DRAFT, POSTED, CANCELLED; one branch and supplier per note; an optional purchase return of the same branch and supplier; header amounts only, stored and never recomputed; a search of 2+ letters matches the number or supplier name.

The J. Returns management row **Debit note management** (`/purchase/debit-notes`, RET-03, Hub BE #1234 / FE #1235) is this same screen (same route and feature): nothing more to build for the list. Raising and posting a debit note stay unbuilt (needs a posted purchase return and the R-08 sign-off).

## Built: Sales returns, read side (RET-01, POS-12, Hub BE #1210 / FE #1211)
`GET /api/v1/sales-returns` (q, status, partyId, branchId, reason, from, to; paging, default 25, max 100), `/options` (reasons + statuses), `/{id}` (ETag); permission `returns.sales.view` (OWNER, BRANCH_MANAGER, PHARMACIST, BILLING_OPERATOR); tables `sales_return` + `sales_return_line` (V202612082200). Classes: `SalesReturnController`, `SalesReturnService`, `SalesReturnStore` (JDBC), `SalesReturnRules`, `SalesReturnStatus`. The invoice number is read with a JDBC join on `sales_invoice` (the sales module has no `api` facade yet, same as purchase returns read `purchase_invoice`); replace the join when a sales facade exists. The web details page `/sales/returns/detail?id=` (FE #1213) reads `GET /sales-returns/{id}` as is: no backend change.
- **Nothing creates a return.** No posted sales invoice exists (billing and posting are not built), so the list is empty for real tenants and tests insert rows with SQL. NOT built: making a return against an invoice, posting (stock back only if saleable, credit note, GST), exchange. The API lists `NEW_RETURN` and `EXCHANGE` as `available: false` with a reason; the page shows them disabled as "Not built yet".
- **Rules chosen by the builder, Prakalya to confirm:** statuses DRAFT, POSTED, CANCELLED, and the list shows all of them (drafts included, like purchase returns; the status filter narrows to one); `summary` covers the whole filtered set: `returnCount`, `netTotal` (POSTED returns only, the value refunded) and `draftCount`; the four reasons (customer changed mind, wrong item given, damaged, expired) are a builder's choice in the lookup list `sales_return_reason`, no adverse-reaction reason because no document supports it; a return belongs to one branch and may name an invoice of the same branch; a walk-in is `party_id` null with the typed name kept in `customer_name`; a line is restocked **only when marked SALEABLE** ("stock back only if saleable"), `restock_state` (SALEABLE, NOT_SALEABLE, PENDING) is a mark and nothing is restocked or moved here; amounts are a snapshot of the sold line (rate, GST); a search of 2+ letters matches the return number, the customer name or the invoice number; the date range filters the return date, inclusive, and has no longest period; returns of every branch of the tenant are listed (no user-branch scoping of reads yet); an unknown branch or customer id is a 404, not an empty list; no window, "without bill" or credit-note rule is enforced (RET-09, R-08 are unconfirmed).

## Built: Sales credit notes, read side (RET-02, `/sales/credit-notes` "Customer adjustments", Hub BE #1214 / FE #1215)
`GET /api/v1/sales-credit-notes` (q, status, partyId, branchId, settleMode, from, to; paging, default 25, max 100) answers `{items, page, size, totalItems, totalPages, summary{noteCount, netTotal, draftCount}, actions[{key, available, reason}]}`; `/options` (statuses + settlement codes with labels); `/{id}` (ETag). Permission `returns.creditnote.view` (OWNER, BRANCH_MANAGER, ACCOUNTANT); table `sales_credit_note` (V202612082400). Classes: `SalesCreditNoteController`, `SalesCreditNoteService`, `SalesCreditNoteStore` (JDBC), `SalesCreditNoteRules`, `SalesCreditNoteStatus`. The sales return and invoice numbers are read with JDBC joins (no sales facade yet).
- **Nothing creates a credit note.** No posted sales return exists (posting, GST, ledger are not built), so the list is empty for real tenants and tests insert rows with SQL. NOT built: raising a note, refund / adjust against outstanding / carry forward, printing, GST. The API lists `NEW_CREDIT_NOTE`, `REFUND`, `ADJUST_OUTSTANDING`, `CARRY_FORWARD` and `PRINT` as `available: false` with a reason; the page shows them as "Not built yet".
- **Rules chosen by the builder, Prakalya to confirm:** statuses DRAFT, POSTED, CANCELLED, all listed (drafts included); `summary` covers the whole filtered set (`netTotal` counts POSTED only); a note belongs to one branch, may name a sales return and an invoice of that branch, and a walk-in is `party_id` null with `customer_name` / `customer_gstin` snapshots; the three settlements are Refund, Adjust against outstanding and Use on future bills (RET-02), kept in the lookup list `credit_note_settle_mode`, undecided (null) while DRAFT or CANCELLED and required once POSTED; header amounts are a snapshot, never recomputed; a search of 2+ letters matches the note number, customer name or return number; the date range filters the note date, inclusive; notes of every branch are listed (no user-branch scoping of reads yet); an unknown branch or customer is a 404; the statutory period for issuing a GST credit note (R-08) is unconfirmed and not enforced.
- The J. Returns management row **Credit note management** (`/sales/credit-notes`, RET-02, Hub BE #1232 / FE #1233) is this same screen (same route and feature): nothing more to build for the list. Raising, posting and settling a credit note stay unbuilt (R-08 unconfirmed; PAGES.md lists OW AC, the screen also shows to the branch manager).

## Built: Supplier claims (RET-04, Hub BE #1192 / FE #1193)
`/api/v1/supplier-claims`: GET list (status, supplierId, branchId, type, q, from, to; paging), `/options`, `/{id}` (ETag); POST create (`Idempotency-Key`, number from series `SUPPLIER_CLAIM`), `/{id}/submit`, `/settle`, `/reject`, `/cancel` (`If-Match`). Permissions `returns.claim.view` / `returns.claim.manage`. A claim is a record: no stock out, no voucher (the Purchase return page and ledger are unbuilt). Rules chosen by the builder, Prakalya to confirm: OPEN to SUBMITTED to SETTLED or REJECTED, OPEN to CANCELLED, a claim that left OPEN is never edited; types Expiry and Breakage (lookup list); claim date is today; supplier must be active, medicine active (discontinued allowed); one line per medicine + batch + expiry; batch and rate are typed, not read from stock (batches carry no supplier); the credit may differ from the amount claimed; credit note date between the claim date and today; 200 lines at most (`meno.returns.claim.max-lines`).

## Module rules
1. Cannot return more than sold/purchased minus previous returns.
2. Returned stock goes back to saleable only if not expired/damaged.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
