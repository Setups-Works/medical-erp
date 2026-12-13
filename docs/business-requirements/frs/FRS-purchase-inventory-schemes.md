# FRS: purchase, inventory and schemes (Hub #34)

> **Draft written 2026-12-13 from `FEATURES.md` (PUR, INV), `DOCUMENT_FIELDS.md` §1, §7, §8, §10, and `CALCULATIONS.md` §5, §9, §11, §17, §18; not yet reviewed by Prakalya.** The card also asks to confirm the ⚠ rules in CALCULATIONS.md with a CA or pharmacist: that is **not done** here. The open rules are listed in section 9 and linked to their researched answers. No rule below is invented.

## 1. Screens and entry points
Purchase: order and tracking (PUR-01, PUR-12, PUR-13), purchase invoice (`/purchase/new`, PUR-02), goods receipt (PUR-03), import (PUR-04), verification against PO and GRN (PUR-14), return (`/purchase/returns/new`). Inventory: batch stock (INV-01), movement ledger (INV-02), near-expiry dashboard (INV-05), low stock (INV-06), adjustments (`/inventory/adjustments`, INV-07), transfers (`/inventory/transfers`, INV-08), valuation (INV-10), opening stock import (INV-11), nightly reconciliation (INV-12), batch view (`/inventory/batches`). Schemes: free quantity, scheme percentage, half scheme (CALCULATIONS §5).

## 2. Fields
Purchase invoice header and line fields: DOCUMENT_FIELDS §1 (supplier, supplier invoice number and date unique per supplier and financial year, rate mode, batch, expiry MM/YYYY, billed and free quantity, MRP, PTR, scheme, trade and cash discount, HSN and GST from the master for the bill date, typed supplier total within the round-off tolerance). Batch: §10. Transfer: §7. Adjustment: §8.

## 3. Rules and calculations
1. **Stock is a ledger.** Stock changes only by inserting `inventory_movement` rows in the same transaction as the document; `stock_balance` is a derived cache reconciled nightly (AGENTS.md rule 4).
2. **Purchase posting:** new batches if needed; IN movement for billed plus free quantity in base units, `unit_cost` = landed cost; weighted-average update; voucher Dr Purchase, Dr Input GST (only if ITC is claimable), Cr Supplier; due date = bill date + credit days (DOCUMENT_FIELDS §1).
3. **Schemes:** free quantity (10 + 1): billed 10, free 1, value zero on the invoice, stock +11, cost per unit = value / 11. Scheme percentage applies before trade discount (⚠ order). Half scheme (10 + ½): free quantity in loose units (CALCULATIONS §5; vectors `schemes/free-and-scheme`).
4. **Landed cost:** freight allocated across lines by taxable value with largest remainder; `landed_value` = taxable + freight share + non-claimable tax; `landed_cost` = landed value / (billed + free) at 4 decimals (§9; vectors `schemes/landed-cost`). Composition or unregistered supplier: their GST is part of landed value.
5. **Valuation:** weighted average per item per branch by default, FIFO by batch as a company setting; free goods enter at zero value (§11; vectors `pricing/margin`).
6. **Reorder:** average daily sale, reorder point, suggested quantity = max(0, max − (on hand + on order − reserved)); available = on hand − reserved (§17; vectors `inventory/reorder-expiry`).
7. **Expiry:** stored as the last day of the expiry month; expired when days left below zero (sale blocked); near expiry within the branch setting (§18).
8. **Corrections:** purchase cancellation is a reversal, never an edit (PUR-08); return to supplier is a debit note with claim tracking (RET-03, RET-04).

## 4. States and transitions
Purchase: DRAFT → POSTED → REVERSED (or corrected by purchase return). PO: open → partially received → closed (PUR-13). Transfer: dispatched (OUT at source into in-transit) → received (IN at destination, short or excess recorded). Batch: active, blocked, recalled (INV-20); MRP revision and expiry correction only through audited actions (INV-19).

## 5. Permissions
Checked as permissions, never roles (ADR-0014). Strings **to define** with the backend owner when each module is built (post purchase, cancel purchase, adjust stock, approve above value limit PLT-19, block batch, revise MRP, override FEFO INV-18). Value limits for approval come from settings.

## 6. Errors and messages
To define per module (Problem Details, friendly text). Implied by the sources: duplicate supplier invoice (PUR-05); expired item on purchase blocked; quantity above available in a batch; totals mismatch against the typed supplier bill; supplier drug licence expired (block, ⚠); negative stock per the branch setting.

## 7. Edge cases
Same batch number with a different expiry or MRP becomes a new batch; supplier bill showing a different GST rate than the master warns and never silently changes; MRP above the NPPA ceiling warns on purchase entry (⚠ CMP-12); offline purchase entry is out of scope for the desktop first release; opening stock import creates batches with cost and expiry (INV-11); nightly reconciliation alerts on drift between balances and ledger (INV-12); import of a distributor CSV remembers supplier item code mapping (PUR-04).

## 8. Reports
Near-expiry (30, 60, 90 days), low stock, stock ledger, valuation, ageing by inward date and expiry bucket (INV-16), pending purchase orders, price change alerts (PUR-09).

## 9. Open questions (⚠ VERIFY with a CA or pharmacist, not decided here)

| Rule | Where it is researched |
|---|---|
| Scheme percentage before or after trade discount | CALCULATIONS §2, §5 |
| Cash discount before or after tax | CALCULATIONS §2, §6a |
| Odd paisa to CGST | CALCULATIONS §3 |
| Suggested PTR formula (trade convention) | CALCULATIONS §9 |
| Expiry return claim basis per distributor | CALCULATIONS §12 |
| Inter-branch transfer between different GSTINs: invoice or challan | RESEARCHED_ANSWERS R-15 |
| Destruction of expired stock: records, witnesses, method | R-20 |
| NPPA ceiling price: warn or block | R-21, DESK_CHECK (corrected 2026-12-13) |
| MSME payment limit and its income-tax effect | R-13 |
| GST on freight and packing charged on the invoice | RULES_TO_CONFIRM |
