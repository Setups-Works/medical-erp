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

## Posting rules and return vouchers (ACX-17, ACC-04, `/finance/posting-rules`, 23-12-2026)
- `V202612231000` (DATA_MODEL.md). `PostingRuleService.code(tenant, event, role, date)` is what the posters call (`SalesVoucherPoster` event SALE, `PurchaseVoucherPoster` PURCHASE, `PartyAdjustmentService` INTEREST_NOTE, `ReturnVoucherPoster` SALES_RETURN / PURCHASE_RETURN): the latest rule not after the document's date, own before default on a tie; none -> 422 `ACCOUNTING_POSTING_RULE_MISSING` and the document does not post. `GET /api/v1/accounting/posting-rules` (`accounting.posting.view`; events, parts with the current rule, coming rules, history, the ledgers a rule may name), `POST` (`accounting.posting.manage`; ledger must be a system ledger of an allowed kind; start today or later, at most 366 days ahead, one rule per part and day: 400 ACCOUNTING_POSTING_ROLE_INVALID / LEDGER_INVALID / LEDGER_KIND / DATE_PAST / DATE_FAR, 409 DATE_TAKEN) and `DELETE /{id}` (only a coming own rule, 409 RULE_STARTED). Audited (`POSTING_RULE`). Defaults reproduce the earlier literals; the payment mode's own ledger still decides cash / bank for receipts and payments (Settings), and expense entries use the ledgers picked on the entry.
- `returns.api.ReturnNoteEvents` (CreditNotePosted / Cancelled, DebitNotePosted / Cancelled) -> `ReturnVoucherPoster`: credit note Dr Sales Return + output tax (+ round off), Cr customer ledger or Cr cash when REFUND; debit note Dr supplier, Cr Purchase Return + input tax; a cancel posts the mirror; one voucher per document. **Nothing publishes these events yet**: posting a credit or debit note is not built (the returns module is read-side only, see `returns/AGENTS.md`); the poster is tested by publishing the events. No write-off document exists, so WRITE_OFF has no rule. `returns` is not a declared Modulith module, so accounting imports its `api` package directly.

## Cash book, bank book, day book (ACC-06, `/finance/ledger`, 23-12-2026)
No table. `BooksReportService` / `BooksReportQueries` / `BooksReportController`: `GET /api/v1/accounting/cash-book` and `/bank-book` (every ledger under the group with system code `CASH_IN_HAND` / `BANK_ACCOUNTS`, found by the recursive group tree like `CashEntryStore.balance`; opening = opening balances + entries before the period; each entry Dr = receipt, Cr = payment, the other ledger of the voucher when there is exactly one, a running balance, closing, up to 2000 entries and `truncated`), `GET /day-book` (every voucher of the period oldest first, `type` filter, `types` the business has, `totalAmount`, paging). Period: From not after To, at most ten years (400 ACCOUNTING_RANGE_INVALID); bad type 400 ACCOUNTING_VOUCHER_TYPE_INVALID. `accounting.books.view`. The ledger statement is the existing `/ledgers/{id}/entries`, printable from the page. Not built: export to Excel / PDF, a branch filter (vouchers carry an optional branch).

The `/finance/cash-book` and `/finance/day-book` routes (ACC-06) are screens only: they read the cash-book, bank-book and day-book endpoints above (`BooksReportController`); no backend change.

## Manual vouchers: journal, contra, receipt, payment (ACX-01, `/finance/journal`, 23-12-2026)
- `V202612231900` (DATA_MODEL.md). `JournalService` / `JournalStore` / `JournalController` (`/api/v1/accounting/journal`): `options` (kinds, branches, the chart's ledgers without customers' and suppliers' own with a `money` flag for cash and bank ledgers, active templates), `GET` (kind, status, q, dates), `POST` (client id; the same id with the same content returns the voucher (200), other content 409 ACCOUNTING_JOURNAL_ID_REUSED), `GET /{id}`, `POST /{id}/reverse` (If-Match, reason; mirror voucher dated today), `templates` (GET, POST, PUT /{id} If-Match). `accounting.journal.view|manage`; audited (`JOURNAL` and the voucher).
- Rules (builder's, confidence C): lines are Dr / Cr amounts (above 0, 2 decimals) with total Dr = total Cr (422 ACCOUNTING_JOURNAL_UNBALANCED); a ledger not on both sides; a JOURNAL uses no cash or bank ledger (400 ACCOUNTING_JOURNAL_MONEY_LEDGER); a CONTRA is one Dr and one Cr, both cash or bank, different (ACCOUNTING_CONTRA_INVALID); a RECEIPT debits cash / bank and credits others (ACCOUNTING_RECEIPT_INVALID); a PAYMENT credits cash / bank and debits others (ACCOUNTING_PAYMENT_INVALID); a customer's or supplier's own ledger is refused (ACCOUNTING_JOURNAL_PARTY_LEDGER) so their outstanding keeps coming from documents; date not in the future and inside a financial year; numbers from the branch's JNL / CTR / RVC / PVC series. The voucher is written through `VoucherStore.insert`, so the period lock (PLT-23) refuses a posting into a locked range and a reversal of one dated in it. Voucher types: JOURNAL, CONTRA, RECEIPT_VOUCHER, PAYMENT_VOUCHER (+ `_REVERSAL`). Not built: per-line narration, recurring vouchers, printing and attaching a document.
