# P3 feature gaps: audit of the later-phase pages that carry P3 features

Date: 2026-12-18. Source: the "DONE WHEN" lists in the bodies of the merged partial-slice PRs (#193, #305, #306, #307, #308, #321, #322) and `npm run agent-task -- phase P3`.

All 41 P3 pages are Completed, but 30 P3 features stay open because each one hangs on a page from P5 to P7 that was merged as a **partial slice**. A feature card closes only when its page is Completed, and a page is Completed only when everything on it is built (`PHASE_CLOSEOUT.md`). The gaps below are what stops that. Nothing here is a guess: each line is copied from the PR that left it out.

## Built on develop (the card waits on the rest of its page)

| Feature | Page | PR |
|---|---|---|
| INV-11 opening stock import, PTY-10 opening balances, AUT-10, PLT-16 | /onboarding/data | #305 |
| CAT-08, PUR-11, MKT-01 (added on the page) | /inventory/reorder | #306 |
| CAT-23, CAT-24, INT-11, INT-12 (medicine reference), CAT-27 (no default warehouses), PRC-12, PRC-13 | /masters/items/new | #193, #307 |
| GST-01 (cess and place of supply in both engines, 86 vectors) | /sales/pos | #321 |
| NAV-05 (grid keys on PO, GRN, adjustments), MKT-08 (change / reset keys) | /me/shortcuts | #322 |
| PRC-01, PRC-04 (typed free qty), PRC-05 (no cash discount), PUR-02, PUR-05, PUR-07 (no supplier ledger), PUR-08, PTY-14 (rate flag only) | /purchase/invoices/new | #308 |

## Not built, by what blocks it

**Needs a rule or licence first (do not build on a guess)**
- CAT-10 bundled medicine database: no written data licence (R-30, R-46).
- INT-11, INT-12, CAT-23: provider, licence and paid plan unconfirmed (⚠, `@prakalya`).
- PLT-26 Marg / Tally / Busy / Vyapar / GoFrugal importers: export layouts not in `RESEARCHED_ANSWERS.md`.
- INT-04 distributor CSV formats: the per-distributor layouts are not researched either. A generic, configurable column-mapping import can be built; named distributor templates need real sample files.

**Needs a foundation that does not exist yet**
- Outstanding bills and ledger opening balances (/onboarding/data): no bill or ledger tables.
- Supplier ledger on posting (PUR-07): no accounts module.
- Default warehouses (CAT-27): no warehouses.
- MKT-01 counter screen: no counter screen; and the whole POS billing screen with its other 28 features (/sales/pos, P6): no sales invoice create path.
- PUR-17 fulfilment rate: needs counter requests.

**Buildable now (candidates, in order of size)**
1. Purchase entry still decides intra / inter-state itself and refuses cess lines: switch it to the shared `PlaceOfSupply` and cess engines (architecture rule 8). Small.
2. NAV-05 F3 party and F5 batch: wire `useGridShortcuts` on purchase invoice entry. Small.
3. PUR-06 landed-cost charges (freight, other charges) on a purchase invoice. Medium, needs a migration.
4. PLT-24 attachments on documents: type and size rules from settings. Medium, needs a migration.
5. PUR-17 expiry risk in the computed min / max. Medium.
6. MKT-08 "synced to desktop". Small, desktop side.
7. INT-04 generic column-mapping CSV import for purchase lines. Large.

## Not for this phase
RPT-12 forecasting (P7), PUR-10 / PUR-16 invoice scan and PDF import (P6 OCR), CAT-13 item images, INV-14 storage reports, INT-10 openFDA.

## What closes each page
A page is Completed when its own DONE WHEN list is fully ticked. Until the "needs a rule" and "needs a foundation" items are resolved, these pages stay partial on purpose: /onboarding/data, /inventory/reorder, /masters/items/new, /sales/pos, /purchase/invoices/new, /me/shortcuts. Do not run `complete-page` on them.
