# Module `payment` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P5 · **Features:** ACC-01, ACC-02, ACC-09

## Purpose
Receipts and payments, allocation to documents, modes, cheques/PDC.

## Owns tables
payment, payment_allocation

## Public API (`payment.api`)
PaymentFacade, OutstandingQuery

## Events published
PaymentRecorded, PaymentReversed

## Allowed dependencies
party::api, tenancy::api (plus, since supplier payments: audit::api, platform::api, purchase::api, sales::api; see the sections below)

## Error codes
PAYMENT_OVER_ALLOCATED

## Module rules
1. Allocation total ≤ payment amount; unallocated = on-account.

Also follow `backend/marunthagam-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.

## How the code is laid out
- Request DTO -> controller (permission, `If-Match`) -> service -> mapper -> entity -> repository; `RequestFlowTest` checks it. `SupplierPayment` and `CustomerReceipt` share `SettlementDocument`.
- `RazorpayClient` holds every call to Razorpay; call it with no transaction open.
- `PaymentVaultTask` and `PaymentGatewayVaultTask` (key rotation) stay plain SQL: they run across businesses and touch only the wrapped key.

## Built so far (P2, business bank accounts, ADM-02, Hub BE #1270, 10-12-2026)
- `GET/POST /api/v1/bank-accounts`, `PUT /{id}` (If-Match): `BankAccountController`, `BankAccountService`, `BankAccountRepository`, table `bank_account` (V202612092200, RLS). Permissions `payment.bank.view` (OWNER, ACCOUNTANT) / `.manage` (OWNER); new permission module `payment`.
- The account number (9-18 digits, typed twice) is envelope-encrypted by `BankAccountCipher` (`meno.payment.vault.*`, own keys; 503 `PAYMENT_VAULT_NOT_CONFIGURED` without one) and only the last four digits are ever returned, audited or logged. No endpoint decrypts it for a client. Duplicates are found by decrypting same IFSC + last four under a per-business advisory lock.
- IFSC directory (`platform::api` `ReferenceLookup`) fills bank and branch; codes missing from Marunthagam's list are looked up online (ADR-0027); unknown IFSC or directory down: the person types them. The number and IFSC never change (add the new account, switch the old one off), so no maker-checker step here (PTY-20 is about suppliers' and customers' accounts).
- Error codes: `PAYMENT_BANK_{HOLDER,IFSC,NUMBER}_INVALID`, `PAYMENT_BANK_NUMBER_MISMATCH`, `PAYMENT_BANK_{NAME,BRANCH}_REQUIRED`, `PAYMENT_BANK_ACCOUNT_TAKEN`, `PAYMENT_BANK_NOT_FOUND`, `PAYMENT_VAULT_NOT_CONFIGURED`, `PAYMENT_VAULT_DECRYPT_FAILED`.
- Rules (builder's, Prakalya to confirm): who may see and manage; an account is never deleted. Not built: linking an account to the ledger (ACX-15) or to the bill's printed bank details, key re-wrapping on rotation.
- Allowed dependencies today: `audit::api`, `platform::api`.

## Built: supplier bank account (PTY-01, Hub #185, 12-12-2026)
- `GET|PUT /api/v1/suppliers/{id}/bank-account` (If-Match to replace), one per supplier, encrypted like `bank_account`; reads `party.api.SupplierLookup`. Needs `party.supplier.view` / `party.bank.manage` (OWNER, ACCOUNTANT; Prakalya to confirm).
- Built (PTY-20, 19-12-2026): maker-checker. With the tenant setting `party.bank_approval_enabled` ON, `PUT` stores a `party_bank_change` (PENDING, number sealed against the target account id) and the account in use is untouched; a different person with `party.bank.approve` approves (`POST .../changes/{id}/approve`, copies the sealed bytes, never opens them) or rejects; the maker withdraws. One waiting change per supplier; approval is refused (409 `PAYMENT_BANK_CHANGE_STALE`) if the account moved on since the request. Several accounts and a UPI ID (19-12-2026): the primary account is what `PUT` replaces and what payments use; extras are added with `POST .../accounts` (up to `party.bank_max_accounts`; they wait for approval like a change, kind ADD), removed with `DELETE .../accounts/{id}`, and `POST .../accounts/{id}/make-primary` swaps the main one (needs `party.bank.approve` while approval is on). The UPI ID is a shape check only (R-64).
- Party merge (PTY-31): a supplier's bank account is NOT moved (payment-diversion risk, sealed per supplier id); `PaymentPartyMergeListener` only counts it for the preview. Saving an account for a merged supplier is 409 `PARTY_MERGED`.

## Built: supplier payments (ACC-02, `/finance/payments`, Hub BE #1318 / FE #1319, 17-12-2026, V202612171500)
**This touches money and stock-of-debt: tech lead Nitheesh (owner of `payment`) must review it before merge.**
- Tables `supplier_payment` (header: `doc_no` from the PAY number series per branch + financial year, `supplier_id`, `payment_date`, `amount numeric(18,4) > 0`, `mode_code` + `mode_label` snapshot, `reference`, `cheque_no/date/bank` all-or-none, `is_pdc` generated (`cheque_date > payment_date`), `status` RECORDED | CLEARED | REVERSED, cleared / reversed who + when, `reversal_reason`, `idempotency_key` + `request_hash`, audit cols, `version`) and `supplier_payment_allocation` (`payment_id`, `invoice_id`, `amount > 0`, unique per pair). RLS on both. Database guards (so the UI and service are never the only check): sum of a payment's allocations <= its amount, a bill's non-reversed allocations <= its grand total (deferred constraint triggers), allocations can't be updated or deleted, a payment can't be deleted, REVERSED is final, status moves one way only, and the money / date / party fields never change after posting.
- Endpoints (`SupplierPaymentController`, `/api/v1/supplier-payments`): `GET /options` (modes from the `payment_mode` master via `sales.api.PaymentModeLookup`, branches, limits, today), `GET` list (supplierId, status, from, to, q, page, size; tab counts + totals ignore the status filter), `GET /{id}`, `POST` (record; **`Idempotency-Key` header required**; replay = 201 with `Idempotent-Replayed: true`, same key + different body = 422 `COMMON_IDEMPOTENCY_MISMATCH`), `POST /{id}/clear` and `POST /{id}/reverse` (both `If-Match`; reverse body `{reason}`).
- Permissions `payment.supplier.view` / `payment.supplier.manage` (OWNER, ACCOUNTANT). Manage covers record, mark cleared and reverse (mine, Prakalya to confirm; no separate approve step).
- Error codes: `PAYMENT_OVER_ALLOCATED`, `PAYMENT_ALLOCATION_EXCEEDS_OPEN`, `PAYMENT_INVOICE_INVALID`, `PAYMENT_INVOICE_BRANCH_MISMATCH`, `PAYMENT_DUPLICATE_INVOICE`, `PAYMENT_MODE_UNKNOWN`, `PAYMENT_CHEQUE_INVALID`, `PAYMENT_DATE_INVALID`, `PAYMENT_NO_FINANCIAL_YEAR`, `PAYMENT_SUPPLIER_NOT_FOUND`, `PAYMENT_BRANCH_NOT_FOUND`, `PAYMENT_NOT_FOUND` (404s), `PAYMENT_STATE_INVALID` (409), `PAYMENT_SEARCH_TOO_SHORT`, `PAYMENT_DATE_RANGE_INVALID`, plus `COMMON_IDEMPOTENCY_MISMATCH` (422), `COMMON_VERSION_CONFLICT` (409), `TENANCY_NUMBER_SERIES_MISSING` (409; the PAY series must be set up per branch).
- Integration: `payment.api.SupplierPaymentLedgerSource` (counted payments with their allocations) is read by `reporting` (supplier ledger = payments are DEBIT entries; supplier outstanding subtracts them). The shared open-amount maths is `common.money.SupplierLedgerMaths` (moved out of `reporting.domain` so `payment` can use the same FIFO without a dependency cycle). `payment` reads bills through `purchase.api.PurchaseLedgerSource.invoices`, debit notes through `returns.api.DebitNoteLedgerSource` (`returns` has no `package-info`, so it is not an allowed-dependency name) and terms through `party.api`.
- **Rules I set myself (mine, Prakalya to confirm):**
  - A payment settles the bills it names FIRST (each up to its open amount); what is not allocated is "on account" and, like debit notes, clears the oldest bills first (FIFO by due date). A named allocation beyond a bill's FIFO-adjusted open amount spills over to credits.
  - A named bill must be a POSTED purchase invoice of the same supplier AND the same branch as the payment; the allocation cannot exceed the bill's open amount (counting every non-reversed payment, post-dated cheques included, so the same rupee is never allocated twice).
  - An inactive supplier can still be paid (we may owe money to a supplier we stopped buying from).
  - Payment date can't be in the future (`meno.payment.max-future-days`, default 0); a cheque date at most `max-pdc-days` (365) after the payment date; at most `max-allocations` (200) bills per payment.
  - Post-dated cheque: recorded with `cheque_date > payment_date`; "Pending clearance" until marked cleared. Config `meno.payment.count-pdc-before-clearance` (default true) decides whether the ledger / outstanding count it from the payment date; false counts only cleared ones (allocation validation always counts it).
  - Cheque details are all-or-none; they are required only for modes listed in `meno.payment.cheque-mode-codes` (default empty = optional for every mode, because the payment-mode master has no cheque flag yet).
  - Reversal needs a reason (1-200); a reversed payment stays on record, stops counting everywhere, and is final (no un-reverse). Mark cleared is only for a payment with cheque details, one way.
- Events `PaymentRecorded` / `PaymentReversed` are **not published yet** (nothing consumes them). Nothing is posted to accounting: no vouchers, no ledger posting (ACX), no bank reconciliation.
- Not built: accounting vouchers / journal posting, bank reconciliation, automatic cheque bounce (ACC-14), customer receipts (ACC-01), payment reminders, advance against a purchase order, TDS, printing the voucher, export, bulk payments.
- Allowed dependencies now: `audit::api`, `platform::api`, `party::api`, `purchase::api`, `sales::api`, `tenancy::api`.

## Customer receipts (/finance/receipts, ACC-01)

- Field collection (MOB-03, `/wholesale/collect`, V202612303700): `payment.collection.record` may read options, record, and read its own receipts; without `payment.customer.manage` it is held to `payment.api.CollectorScope` (implemented by `fieldsales`): own salesman's customers, own branches, no older than `meno.fieldsales.late-days`. `GET /customer-receipts/collect/customers[/{id}/invoices?branchId=]`. Never clear, reverse or bounce. Test: `FieldCollectionIntegrationTest`.

- `/api/v1/customer-receipts`: the twin of supplier payments (idempotent create, clear, reverse; `payment.customer.view` / `.manage`; number series type RCT; same `meno.payment.*` settings).
- Allocations are checked against `payment.api.CustomerOpenInvoices`, implemented in reporting from the Customer outstanding maths, so payment holds no second copy of it.
- Money paid when a bill is made is not a receipt row: reporting reads it from the books (`accounting.api.SaleOwed`).

## Collection tagging (/wholesale/collections, WHS-21, V202612230600)

- `/api/v1/collection-sheets`: a numbered sheet (document type `COL`) hands open sales invoices to a salesman or collector. Lives in `payment` because `payment.api.CustomerOpenInvoices` (read from the customer-outstanding maths in reporting) gives the open amount; `sales.api.SalesmanLookup` gives the people.
- A bill is on one OPEN sheet at a time (partial unique index on `collection_sheet_line(tenant_id, invoice_id) where active`); closing or cancelling a sheet frees its lines. The assigned amount is read by the server when tagged, never sent by the client.
- A `collection_entry` is the collector's report only: amount at most what is left on that bill, dated between the sheet date and today. It never writes the ledger or the invoice balance. Recording the receipt stays on `/finance/receipts`.
- Cancel only while no entry exists. Every change takes `If-Match`; create takes `Idempotency-Key`. Max bills per sheet = `meno.payment.max-allocations`.
- Permissions `payment.collection.view` / `.manage`; errors are `PAYMENT_COLLECTION_*`.

## Cheque management (ACC-16, `/finance/cheques`, 23-12-2026)
- `V202612231100` (DATA_MODEL.md). `ChequeService` / `ChequeController` (`/api/v1`): `cheque-options`, `cheque-formats` (GET; POST; PUT `/{id}` If-Match; the platform's two starting layouts become the business's own on the first call of someone with `payment.cheque.manage`), `cheque-books` (GET ?status; POST a run of leaf numbers, at most `meno.payment.cheque.max-leaves` (200), no number shared with another book of the same bank account; GET `/{id}` with every leaf and the layout; POST `/{id}/close`; POST `/{id}/issue` with Idempotency-Key writes the lowest unused leaf or the named one: payee up to 100 characters, amount above 0 with 2 decimals up to `meno.payment.cheque.max-amount`, date today to `max-post-dated-days` (365) ahead, optional supplier payment (one live cheque per payment)), `cheque-leaves/{id}/clear|cancel|void` (If-Match; cancel and void need a reason; a number is never reused) and `/print` (the leaf, the layout, the account holder), `GET /cheques` (the register: every leaf that is not unused; status, book, q over payee / number / note with leading zeros ignored, cheque date range; counts and the outstanding amount cover all cheques). `payment.cheque.view|manage`; audited (`CHEQUE`).
- Rules are the builder's, confidence C (RESEARCHED_ANSWERS.md). The printed leaf is browser printing at the layout's mm positions (the frontend); the amount in words comes from the existing `amountInWords`. Not built: printing straight to a cheque printer, MICR and bank-specific CTS-2010 security print, matching a cleared cheque to a bank statement, posting the cheque to the books (the payment's voucher already does), stop-payment letters.

## Cheque bounce (ACC-14, `/finance/receipts/bounce?id=`, V202612231520, 23-12-2026)
`ChequeBounceService` / `ChequeBounceController`: `POST /api/v1/customer-receipts/{id}/bounce` (`payment.customer.manage`, If-Match = the receipt's version) reverses the receipt through `CustomerReceiptService.reverse` (invoices open again, voucher mirrored by `CustomerReceiptVoucherPoster`), inserts an immutable `cheque_bounce` row (reason from lookup `cheque_bounce_reason`, day between the receipt date and today, optional note and bank charge), audits (`CHEQUE_BOUNCE`), and tells the holders of `payment.customer.manage` in the app. `GET /customer-receipts/{id}/bounce`, `GET /cheque-bounces[?customerId=]` (count and `flagged` once the count reaches `payment.bounce_flag_after`), `GET /cheque-bounces/options`. A bank charge is accepted only while `payment.bounce_charge_enabled` is on (OFF, R-71, confidence C): then `ChequeBounced` makes accounting post Dr customer, Cr Bank & Card Charges (`ChequeBounceVoucherPoster`, voucher type `BOUNCE_CHARGE`), without GST. Codes: `BOUNCE_NOT_A_CHEQUE`, `BOUNCE_ALREADY_RECORDED`, `BOUNCE_NOT_FOUND`, `BOUNCE_DATE_INVALID`, `BOUNCE_REASON_INVALID`, `BOUNCE_CHARGE_INVALID`, `BOUNCE_CHARGE_OFF`, `BOUNCE_CUSTOMER_NOT_FOUND`. Not built: the charge on the customer outstanding and ledger pages (they read documents, not vouchers), re-presenting a cheque, WhatsApp / SMS to the customer, the flag at the billing counter (POS-17 credit gate).

## Counter payments through Razorpay (POS-08, `/sales/pos`, `/api/v1/counter-payments`, V202612312700)
- `CounterPaymentService` / `CounterPaymentController`, all `sales.bill.create`, own branches only: `GET /gateway` (ready, test mode; never the key), `POST` (Idempotency-Key; a UPI-only payment link for the amount, ends after `meno.payment.gateway.request-minutes`, default 20, at least 16), `POST /{id}/check`, `POST /{id}/cancel` (answers PAID if the customer was first). Uses the business's keys from `payment_gateway_connection`; off in the practice company.
- PAID comes only from Razorpay's own answer with a captured payment. It posts nothing: the screen puts the payment id on the bill as the UPI reference. Save on a UPI bill opens the QR (`RazorpayQr.tsx`) and saves the bill once paid; "Paid another way" or a typed reference saves without it. No database transaction is open during a call to Razorpay.
- Two kinds (V202612313100 `kind`): with live keys a single-use, fixed-amount Razorpay `upi_qr`, scanned inside any UPI app (its picture is fetched by us from `meno.payment.gateway.image-hosts` and sent as a data URI; POS reads the QR out of that poster with `jsqr` and draws only the QR, or shows the poster when it can't be read or asks for another amount). With test keys (UPI apps cannot scan those), or when Razorpay refuses the QR because QR Codes is not switched on for the account, a UPI-only payment link scanned with the camera.
- Codes: `PAYMENT_GATEWAY_OFF`, `PAYMENT_GATEWAY_NOT_CONNECTED`, `PAYMENT_GATEWAY_UNAVAILABLE`, `PAYMENT_REQUEST_NOT_FOUND`, `PAYMENT_REQUEST_AMOUNT_TOO_SMALL`, `PAYMENT_REQUEST_IN_PROGRESS`. Test: `CounterPaymentIntegrationTest`.
- The UPI part of a split bill is asked for the same way (`PaymentDialog.tsx`); the paid amount is locked and stays on the bill if the dialog is closed.

## Online payments after the counter (POS-08, `/finance/online-payments`, V202612320000)
- One path settles a request: `CounterPaymentService.sync` reads it back from Razorpay. The counter's polling, "Ask Razorpay again" and the webhook all use it, and `OnlinePaymentRequest.move` changes an unfinished request only once. PAID also replaces CANCELLED / EXPIRED: late money is never lost.
- Webhook: `POST /payment-gateway/webhook` (`payment.gateway.manage`) makes the address and secret (sealed in `payment_gateway_webhook`, shown once, replaced on each call). Razorpay calls `/api/v1/public/payment-gateway/{hookId}/webhook`; HMAC-SHA256 over the raw body (`X-Razorpay-Signature`), 401 for a wrong id or signature alike. The body only names which payment link, QR or refund to read back; anything else is answered 204 and ignored.
- `GatewayBillLink` ties a paid request to its bill by the payment id in the UPI reference, in the bill's transaction (`SalePosted`) or when the money arrives after the bill. It refuses the bill (409) when the payment is on another bill, was sent back, or is smaller than the bill's UPI amount.
- `GatewayPaymentService` (`/api/v1/online-payments`: `GET`, `GET /{id}`, `POST /{id}/check` with `payment.online.view`; `POST /{id}/refunds` with `payment.online.refund` and Idempotency-Key). Money on no bill, or above what the bill used, goes back by itself and posts nothing. Billed money needs a posted credit note settled by REFUND: at most what is left of the note and of the billed amount. `OnlineRefundMoved` makes accounting post Dr cash, Cr the UPI ledger (the note had credited cash), mirrored if the refund fails, and the cash shift stops counting it as cash paid out when both fall in the same shift. A note whose money went back online can't be cancelled.
- A refund with no answer stays STARTING and counts as sent. It is looked up by its receipt before it is sent again with the same `X-Refund-Idempotency`, so it can't pay twice. Refunds made in Razorpay's own dashboard are not seen.
- Codes: `PAYMENT_REQUEST_ALREADY_USED`, `PAYMENT_REQUEST_REFUNDED`, `PAYMENT_REQUEST_TOO_SMALL`, `PAYMENT_REQUEST_NOT_PAID`, `PAYMENT_REFUND_TOO_MUCH`, `PAYMENT_REFUND_NEEDS_RETURN`, `PAYMENT_REFUND_NOTE_INVALID`, `PAYMENT_REFUND_AMOUNT_TOO_SMALL`, `PAYMENT_REFUND_EXISTS`, `PAYMENT_WEBHOOK_INVALID`. Test: `OnlinePaymentIntegrationTest` (never the real Razorpay).
