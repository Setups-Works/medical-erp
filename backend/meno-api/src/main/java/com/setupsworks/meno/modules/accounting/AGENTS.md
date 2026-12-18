# Module `accounting` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P5–P6 · **Features:** ACC-03…10

## Built so far (AUT-10 / PLT-26, V202612181700)
`ledger_account` (opening balances only), the `ledger_openings` import and `GET /api/v1/accounting/opening-balance-check`; see `imports/AGENTS.md`. The rest below is still to build.

## Vouchers (PUR-07, V202612182800)
`PurchaseVoucherPoster` listens (synchronously, in the posting transaction) to `purchase.api.PurchasePosted` / `PurchaseReversed` and writes `voucher` + `voucher_entry` through `VoucherStore`. Ledgers are found by system code (`system_ledger` copied into `ledger_account` on first use) and by supplier (`ledger_account.party_id`). A voucher is immutable (trigger) and balanced (deferred constraint trigger); one voucher of a kind per source document. `SupplierPaymentVoucherPoster` does the same for `payment.api.SupplierPaymentRecorded` / `Reversed` (Dr supplier, Cr the ledger of the payment mode's `ledger_system_code`). `BooksService` / `BooksQueries` read the books: `GET /api/v1/accounting/ledgers` (+ POST to add a ledger), `/ledgers/{id}/entries`, `/trial-balance`; balances are an amount and Dr or Cr. Not built: ledger groups (ACX-14), posting rules (ACX-17), manual journals, statements, and postings for sales, returns and receipts (those documents are not postable yet).

## Purpose
Chart of accounts, vouchers auto-posted from events, expenses, books, trial balance, P&L, Tally export.

## Owns tables
ledger_account, voucher, voucher_entry, expense, day_close

## Public API (`accounting.api`)
LedgerFacade.balance(account)

## Events published
—

## Allowed dependencies
party::api, tenancy::api

## Error codes
ACCOUNTING_UNBALANCED, ACCOUNTING_PERIOD_LOCKED

## Module rules
1. Listens to PurchasePosted, InvoicePosted, ReturnPosted, PaymentRecorded; listener must be idempotent by source document.
2. Σ debit = Σ credit enforced by trigger.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
