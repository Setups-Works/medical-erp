# FRS: transaction documents (Hub #802)

> **Draft written 2026-12-13 from `docs/product/DOCUMENT_FIELDS.md`, `CALCULATIONS.md`, `FEATURES.md` and `COMPLIANCE.md`; not yet reviewed by Prakalya.** It adds structure (states, permissions, errors, edge cases, open questions) and points to the source tables for every field, so the field rules live in one place. Permission strings and error codes that do not exist yet are marked **to define**; nothing here invents a business or tax rule: open rules are listed in section 9.

## 1. Documents and entry points

| Document | Route | Features | Source section |
|---|---|---|---|
| Purchase invoice | `/purchase/new` | PUR-02, PUR-07 | DOCUMENT_FIELDS §1 |
| Retail POS bill | `/pos` | POS-01…POS-26, POS-30, POS-31 | §2 |
| Wholesale tax invoice (incl. combined bill with returns) | `/sales/invoices/new` | WHS-01…WHS-16, DOC-06, DOC-07 | §3, §3a, CALCULATIONS §22 |
| Sales return / credit note | `/sales/returns/new` | RET-01, RET-02, RET-06, RET-08 | §4 |
| Purchase return / debit note | `/purchase/returns/new` | RET-03, RET-04 | §5 |
| Receipt and payment | accounting | ACC-01, ACC-02, ACC-14 | §6 |
| Stock transfer | `/inventory/transfers` | INV-08 | §7 |
| Stock adjustment | `/inventory/adjustments` | INV-07, INV-09 | §8 |

## 2. Fields
Header and line fields, with required flags and validation, are in DOCUMENT_FIELDS sections 1 to 8 and are the contract; this FRS does not copy them. Every field rule is implemented four times (Zod, Bean Validation, service, database constraint) with the same message (AGENTS.md rule 12). Common to every document (DOCUMENT_FIELDS §0): number from `number_series` at post time, date inside an open financial year and a non-locked period, party and item details snapshotted onto the document, totals computed by the shared engine and never trusted from the client.

## 3. Rules and calculations

| Rule | Reference |
|---|---|
| Line order: gross, scheme, trade discount, taxable, cash discount, GST | CALCULATIONS §2; vectors `gst/`, `pricing/exclusive`, `schemes/free-and-scheme` |
| MRP-inclusive retail back-calculation (GST rounded first, taxable = total minus GST) | §2; vectors `gst/gst-core` (see the finding in `contracts/test-vectors/README.md`) |
| Rounding, odd paisa to CGST, round-off to the rupee | §3 ⚠ |
| Place of supply: CGST + SGST or IGST | §4 |
| Bill discount allocated to lines, largest remainder | §8; `pricing/bill-discount` |
| Landed cost, suggested PTR | §9; `schemes/landed-cost` |
| Margin, weighted average | §10, §11; `pricing/margin` |
| Returns re-priced from the original line | §12 (vectors still missing) |
| Payment allocation FIFO, change, credit check | §13, §14; `accounting/payments` |
| Combined distributor bill | §22; `documents/combined-bill` |

**What posting writes (all in one database transaction, or nothing):** the document row, `inventory_movement` rows, the voucher, the audit entry and outbox events (DOCUMENT_FIELDS §0). The per-document voucher lines are in DOCUMENT_FIELDS §1 to §8 and `CHART_OF_ACCOUNTS.md`. Posted documents are immutable; corrections are credit notes, debit notes or reversals (AGENTS.md rule 6).

## 4. States and transitions
```mermaid
stateDiagram-v2
    [*] --> DRAFT
    DRAFT --> POSTED: post (number assigned)
    DRAFT --> [*]: discard
    POSTED --> REVERSED: same-day cancel with permission and reason, or a reversal entry
    POSTED --> POSTED: corrected only by a linked credit or debit note
```
Drafts write nothing to stock or books. A cancelled document keeps its number (CALCULATIONS §20). Offline documents carry a client UUID and the device series; the server re-validates on sync and raises a conflict instead of silently changing a bill.

## 5. Permissions
Permissions are checked, never role names (ADR-0014). Named in the sources: `sales.invoice.post`, `sales.invoice.cancel`, `sales.discount.override`, `sales.below_cost`. All other actions (post purchase, post return, post adjustment, approve above limit, FEFO override, block batch) use strings **to define** with Kamesh when each module is built; approval limits come from settings (PLT-19), not code.

## 6. Errors and messages
Errors are Problem Details with a stable code. Codes and friendly messages are **to define** per module at build time (pattern: `<MODULE>_<WHAT>`, message in plain words, details in logs). Messages the sources already imply: expired batch blocked, banned item blocked, supplier or retailer drug licence expired (block, ⚠), duplicate supplier invoice, quantity above available, return quantity above sold minus returned, totals differ from the typed supplier bill by more than the round-off tolerance.

## 7. Edge cases
- Offline POS: local evaluation with `billing-engine`, device number series, server conflict on sync (OFFLINE_SYNC.md).
- Posting when the financial year is closed or the period is locked: blocked with a message naming the lock.
- Same item, batch, expiry and MRP on a purchase reuses the batch; any difference makes a new batch.
- Return after a rate or GST change: uses the original line's snapshot (CALCULATIONS §12).
- Multi-branch: user must have access to the branch; inter-branch transfer with different GSTINs is a taxable supply (⚠).
- Cheque bounce reverses the receipt, reopens allocations, may add a bank-charge debit note (ACC-14).
- Idempotency: a replayed create or post with the same `Idempotency-Key` returns the original document.

## 8. Reports
Documents feed day book, sales and purchase registers, stock ledger, GST returns data, party ledger and ageing (RPT features); not specified here.

## 9. Open questions (⚠ VERIFY, not decided here)
Cash discount before or after tax; scheme-before-trade-discount order; odd-paisa split; loose MRP rounding; GST on freight, packing and interest; GST on rate-difference notes; expiry return claim basis per distributor; returns without bill; inter-branch transfer as invoice or challan; supplier-licence expiry blocks or warns; combined bill printing as one tax invoice with linked credit notes. Sources: `docs/compliance/RULES_TO_CONFIRM.md`, `DESK_CHECK_2026-12-13.md`.
