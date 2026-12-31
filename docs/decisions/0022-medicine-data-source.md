# ADR-0022: Indian medicine data source for item create and barcode lookup (CAT-10, INT-11)

- Status: Proposed (drafted for Nitheesh; becomes Accepted when he changes this line)
- Date: 2026-12-13
- Deciders: Nitheesh (Jeeva's comparison, Prakalya's hit-rate check #756 still to come)

## Context
Item create is faster with a source of Indian brands, salts, packs and EAN-13 barcodes. The desk comparison ([MEDICINE_DATA_SOURCES.md](../product/research/MEDICINE_DATA_SOURCES.md)) found no free source with both a clear licence and barcode lookup. Community datasets (about 195,000 to 254,000 rows) have no barcode field and no stated licence. GS1 India DataKart has barcode lookup, with an API only in its Premium tier for GS1 subscribers and no published price.

## Options considered
1. **GS1 India DataKart Premium.** Barcode lookup by GTIN, brand-owner maintained. Price and pharma coverage unknown.
2. **A commercial medicine database (scrape vendors and similar).** Composition data, barcode support unclear, licence for use inside a SaaS unknown.
3. **A community dataset bundled into Marunthagam.** Free, but licence and origin unclear; shipping it could breach someone's rights.
4. **Manual entry only.** Always works, slower for new shops.

## Decision (proposed)
- Item create **never depends on a source**: manual entry stays complete and default (as CAT-10 already says).
- **Do not bundle any community dataset in the product.** Use one only on a developer's machine for demo data.
- Pursue **option 1** first: ask GS1 India for DataKart Premium API pricing and the share of Indian pharma GTINs covered; accept it only if the hit rate on Prakalya's 100 real bill items (#756) is good and the licence allows caching the fields we store.
- If option 1 fails the test, request a sample and licence terms from one commercial vendor (option 2).
- Every filled value records source, source id and fetched date (INT-11), so a source can be replaced without losing provenance.

## Consequences
- INT-11 builds the adapter behind a port, so the source can change.
- A cost line for the chosen source goes into the plan pricing.
- Nothing is blocked now: P3 purchase work uses manual entry.
