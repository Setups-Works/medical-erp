# Test vectors

Format and approval rules: [../AGENTS.md](../AGENTS.md). Formulas: [docs/architecture/CALCULATIONS.md](../../docs/architecture/CALCULATIONS.md).

| File | Cases | Covers |
|---|---|---|
| `gst/cess.json` | 8 | §3a cess on exclusive and MRP-inclusive lines, inter-state (never split), discount before cess, per-line rounding |
| `gst/place-of-supply.json` | 6 | §4 delivery state from GSTIN, state on record or the branch |
| `gst/gst-core.json` | 10 | MRP-inclusive retail at 0 / 5 / 18 %, intra vs inter-state, discount before back-calculation, odd paisa split ⚠, mixed rates, round-off up and down |
| `pricing/exclusive.json` | 6 | PTR (GST-exclusive) lines, trade discount, multi-line, large quantity, half-up at the third decimal, 100 % discount |
| `schemes/free-and-scheme.json` | 6 | Free quantity, scheme % then trade discount ⚠, the same with `discountOrder: TRADE_FIRST` (PRC-05, two cases), half scheme in loose units, inter-state scheme |
| `pricing/loose-sale.json` | 4 | §7 loose tablets from a strip |
| `pricing/bill-discount.json` | 4 | §8 bill discount split by largest remainder |
| `pricing/margin.json` | 8 | §10 margin and mark-up, §11 weighted average |
| `schemes/landed-cost.json` | 7 | §9 freight allocation, landed cost, suggested PTR |
| `accounting/payments.json` | 8 | §13 FIFO allocation, change due, §14 credit check |
| `accounting/interest-tds.json` | 10 | §15 simple and compound interest, §16 TDS above threshold |
| `inventory/reorder-expiry.json` | 8 | §17 reorder point and quantity, §18 expiry status |
| `documents/combined-bill.json` | 3 | §22 combined distributor bill with returns, replacement and charges |

**88 cases, all `"draft"`, all passing** (the 14 cess and place-of-supply cases were added on 15-12-2026 by `scripts/vectors/generate_cess_vectors.py`) in `packages/billing-engine` (`pnpm --filter @meno/billing-engine test`). The first 20 come from `scripts/vectors/generate-draft-vectors.ts` (Hub teaching engine); the other 52 from `scripts/vectors/generate_extended_vectors.py`, an independent Python implementation — so the TypeScript engine was checked against numbers it did not produce. Before any engine treats them as the contract:

1. Prakalya recomputes each case by hand (or in a spreadsheet) and records it in `source`.
2. Cases that touch a ⚠ rule (odd-paisa split, scheme order, cash discount) wait for the CA's answer in `docs/compliance/RULES_TO_CONFIRM.md`.
3. Nitheesh approves, and `status` becomes `"confirmed"`. Engines may skip `draft` cases in CI but must report them.

Still missing: returns re-pricing (§12, uses §2 with the original line), ageing buckets (§15), ceiling-price check (§19), cess, FIFO valuation (§11 alternative). Add when the related rules are confirmed.

## Recompute (Hub #965, 2026-12-13)

`python3 scripts/vectors/recompute_vectors.py` recomputes all 72 cases from `CALCULATIONS.md` with Python Decimal, without reading any engine. **72 of 72 match**; each case's `source` says so. `status` stays `"draft"`: approval is Nitheesh's, and the ⚠ rules still wait for the CA.

One finding for Prakalya and the CA: §2 says `taxable = total / (1 + rate)`, but the vectors (and so both engines) round GST to 2 dp first and set `taxable = total − GST`, so a bill at MRP 249.00 totals exactly 249.00. The literal reading gives taxable 211.0169 and a total of 248.9969. Four cases depend on this (gst-core: 18% intra, 18% inter-state, mixed rates, round-off downwards; the loose-sale cases use the same rule). Suggest adding the convention to §2.
