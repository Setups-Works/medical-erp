# Module `accounting` — AGENTS.md

**Chart of accounts (ACX-11, ACX-15):** `ChartService` creates the 24 groups and 43 ledgers (`system_ledger_group`, `system_ledger`, from `contracts/reference-data/chart-of-accounts.v1.json`) on `tenancy.api.CompanySetUp` and on the first `GET /api/v1/accounting/chart`. System records are renamable (`PUT /ledgers/{id}`, `PUT /ledger-groups/{id}`), never deletable (trigger `protect_system_account`). `POST /ledger-groups` adds a sub-group, `PUT /ledgers/{id}/opening` sets an opening balance, and `GET /chart` gives every supplier, customer and retailer (`party.api.PartyDirectory`) a ledger under Sundry Creditors or Debtors, named as the party (ACX-16). A ledger and a sub-group keep their group's nature (trigger `check_account_nature`). Every posted sale posts a `SALES` voucher (`SalePosted`, `SalesVoucherPoster`, ACC-04); `CashPosition` posts any older sale first. Sales returns and customer receipts are not posted yet. Expenses and other income (`/cash-entries`, ACC-05 / ACX-02) are one voucher each (`EXPENSE` / `INCOME`, source id from the client), reversed by a `_REVERSAL` voucher, never edited. A ledger openings import records the opening on a seeded ledger that has none instead of refusing it as a duplicate.

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P5–P6 · **Features:** ACC-03…10

## Built so far (AUT-10 / PLT-26, V202612181700)
`ledger_account` (opening balances only), the `ledger_openings` import and `GET /api/v1/accounting/opening-balance-check`; see `imports/AGENTS.md`. The rest below is still to build.

## Vouchers (PUR-07, V202612182800)
`PurchaseVoucherPoster` listens (synchronously, in the posting transaction) to `purchase.api.PurchasePosted` / `PurchaseReversed` and writes `voucher` + `voucher_entry` through `VoucherStore`. Ledgers are found by system code (`system_ledger` copied into `ledger_account` on first use) and by supplier (`ledger_account.party_id`). A voucher is immutable (trigger) and balanced (deferred constraint trigger); one voucher of a kind per source document. `SupplierPaymentVoucherPoster` does the same for `payment.api.SupplierPaymentRecorded` / `Reversed` (Dr supplier, Cr the ledger of the payment mode's `ledger_system_code`). `BooksService` / `BooksQueries` read the books: `GET /api/v1/accounting/ledgers` (+ POST to add a ledger), `/ledgers/{id}/entries`, `/trial-balance`; balances are an amount and Dr or Cr. Not built: ledger groups (ACX-14), posting rules (ACX-17), manual journals, statements, and postings for sales, returns and receipts (those documents are not postable yet).

## Contra vouchers and interest notes (PTY-25, PTY-29, V202612191000)
`PartyAdjustmentService` / `PartyAdjustmentController` (`/api/v1/accounting/party-adjustments`): a **contra** sets what a linked customer-and-supplier owes us against what we owe them (Dr supplier ledger, Cr customer ledger), for at most `min(receivable, payable)` less earlier posted contras; an **interest note** charges the customer's interest on overdue invoices that earlier, not reversed, notes have not billed (Dr customer ledger, Cr `INTEREST_RECEIVED`), GST on interest NOT included (R-06 awaits sign-off). Both: own number series (`CNT`, `INN`, set up per branch and year like `PAY`), `Idempotency-Key` replay, immutable (reversal posts the mirror voucher), audited, OFF until `party.contra_enabled` / `party.interest_note_enabled` (R-35 confidence C). The amounts come from `accounting.api.PartyBalances`, implemented in `reporting` (`PartyBalancesAdapter`); `reporting` reads the set-off through `accounting.api.ContraTotals`, so the net position shows balances after contras. Codes: `ACCOUNTING_CONTRA_OFF / _NOT_LINKED / _EXCEEDS`, `ACCOUNTING_INTEREST_NOTE_OFF / _NOTHING_NEW`, `ACCOUNTING_ADJUSTMENT_NOT_FOUND / _REVERSED`, `ACCOUNTING_AMOUNT_INVALID`, `ACCOUNTING_NO_FINANCIAL_YEAR`. The customer and supplier ledger and outstanding pages list them (`accounting.api.PartyAdjustmentLedgerSource`, `reporting.PartyAdjustmentDocs`): an interest note is a debit like an invoice (and carries no interest of its own), a contra is a credit on the customer side and a payment on account on the supplier side; reversed ones are not listed. Both balances in `contra-available` and the net position are already after earlier contras. The credit list (`/finance/credit`) counts them too (`PartyAdjustmentLedgerSource.forCustomers` reads them in one query for the whole page).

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

## General ledger drill-down (ACX-13, `/finance/ledger`, 23-12-2026)
- No table. `GET /api/v1/accounting/vouchers/{id}` (`accounting.books.view`, `BooksService.voucher`): the voucher (date, type, narration, total, branch) with every line (ledger, Dr / Cr) and `sourceType` / `sourceId` of the document that made it; 404 ACCOUNTING_VOUCHER_NOT_FOUND (also another business's). `LedgerView` now carries `systemCode` (null for the business's own ledgers) so a dashboard tile can open the cash or bank ledger (`/finance/ledger/?code=CASH`). Source types: SALES_INVOICE, PURCHASE_INVOICE, SUPPLIER_PAYMENT, CUSTOMER_RECEIPT, PARTY_ADJUSTMENT, cash entries. Not built: a posted-document viewer for every source (the frontend maps a source to the page that can show it; unknown sources get no link), opening a voucher by number, export.

## Ledger groups page (ACX-14, `/finance/account-groups`, 23-12-2026)
No backend change: the page uses `GET /accounting/chart`, `POST /ledger-groups` and `PUT /ledger-groups/{id}` (ACX-11). "System groups locked" is read as: never deletable (trigger), kept in place; renaming stays allowed (the earlier ACX-11 decision). Not built: moving a group under another parent, deleting a group of your own.
