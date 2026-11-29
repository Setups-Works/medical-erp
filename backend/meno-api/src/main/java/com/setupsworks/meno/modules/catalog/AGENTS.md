# Module `catalog` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P2 · **Features:** CAT-01…14

## Purpose
Item (medicine) master, manufacturers, compositions, HSN, units, barcodes, categories, rack locations, substitutes, banned list.

## Owns tables
item, manufacturer, composition, item_composition, hsn, category, barcode, item_branch_setting, substitute_group, banned_drug

## Public API (`catalog.api`)
CatalogFacade.findItem(id), search(q), itemSnapshot(id)

## Events published
ItemChanged

## Allowed dependencies
taxation::api, tenancy::api (planned; none used yet)

## Built so far (P2, Medicine list, Hub BE #1044, 30-11-2026)
- `V202611301000__catalog_item.sql`: `manufacturer` (tenant master, name unique per tenant ignoring case) and `item`
  (CAT-01 core) shaped on DrugDB's product (INT-12): name, print name, brand, generic name, `composition` (text as
  DrugDB gives it; structured salts come with CAT-15), manufacturer, dosage form, `pack_type` + `pack_quantity` +
  `pack_label`, `schedule` / `rx_required` (null until a pharmacist confirms), `hsn_code` (HSN master later),
  `source` MANUAL | DRUGDB | PURCHASE_IMPORT + `source_id` + `source_fetched_at` (INT-11: where a value came from).
  RLS, version, generated `search_text` with a pg_trgm GIN index (created only where the extension is allowed;
  Azure needs `azure.extensions=PG_TRGM`). Platform list `lookup_option` `drug_schedule` (codes only, no rules).
- Permission `catalog.item.view` (OW BM PH IM BO).
- `GET /api/v1/items?q&manufacturerId&dosageForm&schedule&status&page&size` (page envelope; q 2+ letters over
  name / brand / generic / composition / code, names starting with q first; `schedule=NONE` = not set yet) and
  `GET /api/v1/items/options` (manufacturers and dosage forms in use, schedule list). Read-only: no create / edit
  yet (Add medicine page).
- Never store DrugDB's catalogue: only the products a pharmacy saves (DrugDB terms, R-46). Tests and mocks use
  synthetic medicines.

## Error codes
CATALOG_DUPLICATE_BARCODE, CATALOG_ITEM_INACTIVE, CATALOG_ITEM_BANNED, CATALOG_SEARCH_TOO_SHORT (400), CATALOG_SCHEDULE_UNKNOWN (400)

## Module rules
1. Search must use trigram index; p95 < 150 ms for 50k items.
2. Schedule and Rx flags are mandatory for medicines.
3. Never hard-delete items with stock or history — deactivate.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
