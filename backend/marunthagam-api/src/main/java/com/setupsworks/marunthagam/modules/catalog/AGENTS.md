# Module `catalog` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P2 · **Features:** CAT-01…14, CAT-28

## Purpose
Item (medicine) master, manufacturers, compositions, HSN, units, barcodes, categories, rack locations, substitutes, banned list.

## Owns tables
item_bundle, item_bundle_line (built, CAT-26), item, manufacturer, composition, item_composition, hsn, category, unit, rack (built), barcode, item_branch_setting, substitute_group, banned_drug

## Public API (`catalog.api`)
CatalogFacade.isDiscontinued(id) (built, CAT-28); hsnInUse() / itemsWithoutHsn(limit) / countItemsWithoutHsn() (built, GST-11 masters check, over `ItemRepository`); `scheduleRetention(code)` / `drugSchedules()` (prescription capture); `scheduleRules()`, `restrictedItems(...)`, `restrictedGroups()`, `countRestrictedAmong(ids)`, `classifiedItem(id)` (built, read side of compliance "Restricted medicine alerts" CMP-09, over `RestrictedItemQueries`; "restricted" = active medicine with a schedule other than `UNSCHEDULED_CODE` ("OTC", the platform list's no-schedule code) or `rx_required` true); findItem(id), search(q), itemSnapshot(id) (planned); `ItemsMerged` event (built)

## Events published
ItemChanged (planned); **ItemsMerged(tenantId, keepId, mergedId)** (built, `catalog.api`, Spring `ApplicationEvent` published inside the merge transaction)

## Allowed dependencies
audit::api (records item / manufacturer changes); tenancy::api (`TenantFacade.isActiveState`, for a GSTIN's state code); taxation::api (planned)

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

## Built so far (P2, Edit medicine, Hub BE #1046, 30-11-2026)
- `V202611301200__catalog_item_manage.sql`: permission `catalog.item.manage` (OW BM IM). No table changes.
- `GET /api/v1/items/{id}` (`catalog.item.view`; `ETag` = version), `GET /api/v1/items/form-options`
  (`catalog.item.manage`: every active manufacturer, dosage forms in use, schedules) and `PUT /api/v1/items/{id}`
  (`catalog.item.manage`; whole set of values, `If-Match` = version, blank text clears a field). `ItemEditService` +
  `ItemRepository` (row locked while the version is compared).
- `manufacturerName` picks the tenant's manufacturer by name ignoring case, or adds it (`on conflict` on
  `ux_manufacturer_tenant_name`; audited CREATE MANUFACTURER).
- Audit: one UPDATE ITEM entry per save with only the changed values before / after (manufacturer by name). Saving
  unchanged values writes nothing and keeps the version. Deactivate = `active: false` (rule 3; no delete endpoint).
- Code unique per tenant ignoring case (409 CATALOG_ITEM_CODE_TAKEN, checked first and caught from the index on a race).
- Body field errors come back as `COMMON_VALIDATION_FAILED` with `errors[]` (`common/error`, Hub #487); the web form
  puts them next to its fields.

## Built so far (P2, Medicine details, Hub BE #1048, 01-12-2026) — partial
- No table changes. `GET /api/v1/items/{id}/history?size` (`catalog.item.view`, default 20, max 100): this medicine's audit
  entries newest first with person name and the changed values (`ItemHistoryService` over `audit::api` `AuditHistory`).
  Another tenant's medicine is 404 CATALOG_ITEM_NOT_FOUND.
- Not built (the tables don't exist yet): stock by branch (inventory), batches (purchase), substitutes (CAT substitute
  master). The page says so; add their endpoints when those masters land.

## Built so far (P2, Medicine categories, Hub BE #1050, 01-12-2026)
- `V202612011400__catalog_category_storage.sql`: `item_category` (kind CATEGORY | THERAPEUTIC_CLASS, two levels enforced by a
  composite foreign key) and `storage_condition` (optional min / max °C, cold-chain flag). RLS, version, audit columns.
  No new permission: everything needs `catalog.item.manage` (OW BM IM, the page's roles).
- `GET|POST /api/v1/item-categories` and `PUT /api/v1/item-categories/{id}` (name, active; If-Match = version; the whole
  tree comes back in one list, not paged); `GET|POST /api/v1/storage-conditions` and `PUT …/{id}` (whole set of values).
  `CategoryService` + `CategoryRepository`; `StorageConditionService` + `StorageConditionRepository` (both JPA flow, like Brand).
- Rules (mine, from catalog rule 3 and the two-level tree of CAT-25): never deleted, only inactive; a name is unique under
  its parent ignoring case; a sub-group needs an active top-level parent of the same kind; a parent can't become inactive
  while it has active sub-groups, and a sub-group can't become active under an inactive parent. Unchanged save = no new
  version, no audit entry. Audit entities ITEM_CATEGORY and STORAGE_CONDITION.
- Not built: medicines pointing at a category / class / storage condition (Add medicine, CAT-25), what cold chain triggers
  at goods receipt (purchase), moving a sub-group to another parent. No default groups or conditions are seeded: the
  documented examples (2–8 °C, below 25 °C) are the pharmacy's to add until the BA confirms a default list.

## Built so far (P2, Generic / salt master, Hub BE #1052, 01-12-2026)
- `V202612011600__catalog_salt_composition.sql`: `salt`, `composition`, `composition_line` (see DATA_MODEL.md) and the platform
  list `strength_unit` (codes and labels only). RLS, version, audit columns. No new permission: reading needs
  `catalog.item.view`, changing needs `catalog.item.manage`.
- `GET /api/v1/salts/options` (units), `GET|POST /api/v1/salts`, `PUT /api/v1/salts/{id}` (name, active; If-Match);
  `GET|POST /api/v1/compositions`, `PUT /api/v1/compositions/{id}` (only `active`; If-Match). Lists are page envelopes with
  `q` (salt name contains it, names starting with it first; compositions: has such a salt) and `active`.
  `SaltService` + `SaltRepository`, `CompositionService` + `CompositionRepository` (JPA flow, like Brand).
- Rules (mine, from the feature text and catalog rule 3; Prakalya to confirm): a salt name is unique per tenant ignoring
  case and extra spaces; a composition has 1 to 10 salts, each once, strength above zero with up to 3 decimals, a unit from
  the list; the same set of salt + strength + unit is refused (409 CATALOG_COMPOSITION_EXISTS) in any line order; compositions
  are never edited, only made inactive; a salt can't become inactive while an active composition uses it, can't join a new
  composition while inactive, and a composition can't be made active while one of its salts is inactive. Audit entities
  SALT and COMPOSITION; an unchanged save writes nothing.
- Not built: medicines pointing at a composition (Add medicine, CAT-01 / CAT-25), generic substitutes by composition (CAT-09,
  P4), salt-wise search with stock (MKT-02), importing salts from DrugDB (CAT-23). Salt synonyms and salt-class lists are
  not part of this page. The unit list needs the BA's confirmation before it is final; it is data (`lookup_option`), so
  changing it needs no code.

## Built so far (P2, Brand master, Hub BE #1054, 01-12-2026) — Brand page only
- `V202612011800__catalog_brand.sql`: `brand` (name, optional manufacturer and marketer from the `manufacturer` table, active)
  and a `unique (id, tenant_id)` on `manufacturer` for the composite foreign keys. RLS, version, audit columns. No new
  permission: everything needs `catalog.item.manage` (OW BM IM, the page's roles).
- `GET /api/v1/brands/options` (active manufacturers), `GET|POST /api/v1/brands`, `PUT /api/v1/brands/{id}` (whole set of values;
  If-Match). The list is a page envelope: `q` (name contains it, names starting with it first), `companyId` (manufacturer OR
  marketer), `active`. Each brand carries `itemCount`, the medicines whose brand text equals its name. First resource on the DTO / mapper / JPA flow (`docs/api/ENDPOINT_CHANGES.md`): `dto/`, `BrandMapper`, `Brand`, `BrandRepository`; the permission is on `BrandController`.
- Rules (mine, from catalog rule 3; Prakalya to confirm): a name is unique per tenant ignoring case and extra spaces; manufacturer and
  marketer are optional, must be the tenant's own, and a company that is inactive can't be newly chosen (a brand keeps one it already
  has); never deleted, only inactive. Audit entity BRAND with companies by name; an unchanged save writes nothing.
- Not built: linking medicines to a brand (item.brand stays text). The Manufacturer master page (below) completes CAT-16.

## Built so far (P2, Manufacturer master, Hub BE #1056, 01-12-2026)
- `V202612011900__catalog_manufacturer_details.sql`: `manufacturer` gains the manufacturer / marketer flags (at least one), GSTIN
  (unique per tenant), contact person, mobile, email, address (see DATA_MODEL.md). Needs `catalog.item.manage` (OW BM IM).
- `GET|POST /api/v1/manufacturers`, `PUT /api/v1/manufacturers/{id}` (whole set of values; If-Match). The list is a page envelope: `q`
  (name, GSTIN or contact person contains it, names starting with it first), `role` MANUFACTURER | MARKETER, `active`. Each company
  carries `brandCount` (brands it makes or sells) and `itemCount` (medicines naming it as manufacturer). `ManufacturerService`,
  `ManufacturerRepository` (JPA flow, like Brand); `catalog` now depends on `tenancy::api` (the GSTIN's state code).
- Rules (mine, from the feature text; Prakalya to confirm): a name is unique per tenant ignoring case; at least one of manufacturer /
  marketer; the GSTIN gets the shape, PAN (chars 3–12), check-character and state-code checks of GSTIN_FETCH.md §4 and belongs to one
  company per tenant (fetching details from the GST portal is PTY-15, not here); phone is an Indian mobile number; email is stored
  lower-case; never deleted, only inactive, and not while an active brand is made or sold by the company. The manufacturer / marketer
  flags are descriptive for now: the Brand form still offers every active company in both lists. Audit entity MANUFACTURER; an unchanged
  save writes nothing. Edit medicine still adds a company by name on the fly (a manufacturer with no details).
- Not built: GSTIN fetch / verification from the GST portal (PTY-15, INT-17), landline numbers, a company's several contacts or
  addresses, merging duplicate companies (CAT-11).

## Built so far (P2, Drug classification, Hub BE #1058, 01-12-2026)
- `V202612012000__catalog_schedule_rule.sql`: `schedule_rule` per tenant and platform drug schedule (Rx required, register required,
  retention years, source) and the permission `catalog.schedule.manage` for OWNER and PHARMACIST (the page's roles OW PH; billing
  operators and managers don't get it). RLS, version (1 on the first save), audit columns.
- `GET /api/v1/drug-schedules` (the six platform schedules in list order, each with what was recorded, `itemCount` and the
  tenant's `unclassifiedItemCount`; not paged) and `PUT /api/v1/drug-schedules/{code}` (whole set of values; If-Match = version, 0
  while nothing is recorded). `DrugScheduleService` + `ScheduleRuleRepository` (JPA flow, like Brand).
- **No statutory value is shipped or hard-coded** (root AGENTS.md §9; RULES_TO_CONFIRM: schedule_rule ⚠). Every value starts as
  "not confirmed yet"; the pharmacy records what its pharmacist confirmed and the source. Nothing blocks or changes a sale on these
  values yet: enforcement at POS (F4 prescription check, H1 / X register, CMP-10) comes only after the BA confirms the rules in
  COMPLIANCE.md. Open questions are on Hub task #1058 for @prakalya (field set, who owns the values, retention unit).
- Rules (mine): retention is whole years 0–100 (a sanity bound, not a legal figure); an unchanged save writes no row, version or
  audit entry; an unknown schedule is 404 CATALOG_SCHEDULE_NOT_FOUND. Audit entity SCHEDULE_RULE.
- Not built: adding or renaming schedules (they are the platform list), per-state rules, the sale-time checks, the schedule
  register (R-18), banning a schedule from sale (NDPS), a medicine's own schedule (Edit medicine already sets it).

## Built so far (P2, Unit master, Hub BE #1060, 01-12-2026)
- `V202612012100__catalog_unit.sql`: `unit` (code, name, `allows_decimal`, active; see DATA_MODEL.md) with `unique (id, tenant_id)` for
  the future `unit_conversion` composite foreign keys. RLS, version, audit columns. No new permission: reading needs
  `catalog.item.view`, changing needs `catalog.item.manage`. **No units are seeded**: tablet / strip / box / bottle / ml are the
  pharmacy's to add until the BA confirms a default list (same stance as categories).
- `GET /api/v1/units?q&active&page&size` (page envelope; q = code or name contains it, those starting with it first),
  `POST /api/v1/units` (`{ code, name, allowsDecimal }`, 201 + ETag) and `PUT /api/v1/units/{id}` (whole set of values
  `{ code, name, allowsDecimal, active }`; If-Match = version). `UnitService` + `UnitRepository` (JPA flow, like Brand).
- Rules (mine, Prakalya to confirm): the code is 1–10 letters or digits, trimmed and stored upper-case, unique per tenant in any case
  (409 CATALOG_UNIT_CODE_TAKEN, checked before the name); the name is unique per tenant ignoring case and extra spaces (409
  CATALOG_UNIT_NAME_TAKEN); both are checked first and caught from the unique indexes on a race; `allowsDecimal` = quantities in the
  unit may have up to 3 decimals (qty numeric(14,3)), false = whole numbers only; never deleted, only inactive (no DELETE endpoint);
  an unchanged save writes no version or audit entry. Audit entity UNIT with the changed values before / after.
- Not built: medicines pointing at a unit (conversions are built, see "Unit conversion" below)
  (pack / loose unit on Add medicine), enforcing `allowsDecimal` on quantities (purchase / sales, once items carry a unit), blocking
  deactivation of a unit in use (nothing uses one yet).

## Built so far (P4, Unit conversion, Hub BE #1172, 06-12-2026) — partial

- Table `unit_conversion` (V202612061700): one row says "1 larger unit = factor smaller units" (`numeric(14,3)`, CHECK `factor > 1`, `from <> to`), composite FKs to `unit(id, tenant_id)`, `unique (tenant_id, from_unit_id)` (a unit converts into at most one smaller unit), RLS, audit columns, version.
- API `/api/v1/unit-conversions`: `GET` (list + chains, `catalog.item.view`), `POST` (201 + ETag), `PUT /{id}` (If-Match, body `{factor}`), `DELETE /{id}` (all `catalog.item.manage`). Chains are computed from the rows (Box → Strip → Tablet, total 1 Box = 100 Tablet). Facade `catalog.api.UnitConversions.factor(larger, smaller)` for later modules.
- Audited with `AuditEntity.UNIT_CONVERSION` (shown under Tax in the Activity timeline). A save with the same factor changes nothing (no version, no audit).
- Rules are the builder's, Prakalya to confirm: factor above 1 with up to 3 decimals; both units active; a fraction only into a unit that allows decimals; one conversion per larger unit; no loops.
- Error codes: `CATALOG_UNIT_CONVERSION_FACTOR` (400), `CATALOG_UNIT_CONVERSION_SAME_UNIT` (400), `CATALOG_UNIT_NOT_FOUND` (404), `CATALOG_UNIT_CONVERSION_NOT_FOUND` (404), `CATALOG_UNIT_INACTIVE` (409), `CATALOG_UNIT_CONVERSION_FRACTION` (409), `CATALOG_UNIT_CONVERSION_EXISTS` (409), `CATALOG_UNIT_CONVERSION_LOOP` (409).
- Not built: CAT-05 loose / strip sale and loose MRP (medicines have no unit or pack fields yet); blocking removal or deactivation of a unit that a conversion uses.

## Built so far (P4, Substitute medicines, Hub BE #1174, 06-12-2026) — lookup only

- `GET /api/v1/items/{id}/substitutes` (`catalog.item.view`, read only, no audit): other **active** medicines of the business with the same composition and the same dosage form, by name, at most 100 (`truncated`). Answer: `item` (what was matched on), `unavailableReason` (`NO_COMPOSITION`, `NO_DOSAGE_FORM`, else null), `items` (id, code, name, brand, manufacturer, pack label, schedule + label, `scheduleDiffers`, `discontinued`). Discontinued substitutes are listed with a flag; the facade leaves them out.
- Match rule (builder's, Prakalya to confirm): `item.composition_key` (generated column, V202612061800, function `item_composition_key`) = lower case, brackets read as spaces, spaces collapsed, no space between a number and its unit, salts split on `+` and sorted; dosage form equal ignoring case. So "Caffeine 30 MG + paracetamol 500mg" = "Paracetamol (500mg) + Caffeine (30mg)". Different strength or form, or fewer salts, never match. Indexed by `ix_item_substitutes (tenant_id, composition_key, lower(dosage_form))`.
- Facade `CatalogFacade.substituteIds(itemId)`: active, not discontinued, by name, for POS when a medicine is out of stock.
- The medicine's own schedule is compared: `scheduleDiffers` is true when a substitute's schedule is not the same, so the screen can warn.
- Not built: stock of each substitute and showing substitutes at the counter (inventory ledger and billing); matching through the structured `composition` table (medicines don't point at it yet); brand-versus-generic ranking, price and margin.

## Built so far (P3, Medicine reference, Hub #761 CAT-24 / #762 INT-12, 07-12-2026)

- `GET /api/v1/medicine-reference/search?q=&limit=` (2 to 80 characters, limit 1 to 20, `Cache-Control: no-store`) and `GET /api/v1/medicine-reference/products/{DDID…}` (`MedicineReferenceService`, `catalog.item.manage`, via `integrations::api` `MedicineReference`; the browser never calls the provider). Errors: `CATALOG_REFERENCE_QUERY_INVALID` / `_ID_INVALID` 400, `_NOT_FOUND` 404, `_RATE_LIMITED` 429 (per tenant, `meno.catalog.medicine-reference.lookups-per-minute-per-tenant` = 60 ⚠ Prakalya; `retryAfterSeconds` when the provider sent one), `_UNAVAILABLE` 503 (also when no provider is set: the form works by hand). Nothing is stored by these calls.
- `POST /items` takes an optional `referenceId` (DDID…, pattern-checked): the item is saved with `source = DRUGDB`, `source_id`, `source_fetched_at` (`Item.filledFrom`, same transaction) and the audit entry carries `source` / `sourceId`. Without it the source stays MANUAL. HSN, GST, schedule, Rx and barcodes are never filled from the reference; MRP is a hint on screen only.
- Test: `MedicineReferenceIntegrationTest` (stub provider; search, bad input never reaches the provider, error codes, per-tenant limit, tenant isolation, source saved).

## Built so far (P2, Add medicine + Barcodes, Hub BE #1176 / FE #1177, 07-12-2026) — partial

- `POST /api/v1/items` (`ItemAddService`, `catalog.item.manage`, 201 + ETag + Location, body `Created{item, profile}`, audited CREATE incl. the new fields): name, code, print name, brand, generic, composition, manufacturer (found or added by name), dosage form, pack, schedule / Rx (empty until confirmed), HSN, plus CAT-25 identity: department and nature (lookup lists `item_department`, `item_nature`), category, therapeutic class, storage condition, shelf life and warranty (1 to 600 months, sanity bounds), pack and loose unit, own GST rate, tax inclusive, barcode / batch enabled, remarks, and up to 20 barcodes (+ optional own-label one). The import uses `ItemProductFields.DEFAULT` for these.
- Also `GET /items/add-options` (lists for the form, `maxBarcodes`), `GET /items/hsn-tax?hsn=` (the GST the HSN carries today), `GET /items/{id}/profile` (`ItemProfileService`: department, units, GST in force, barcodes).
- GST rule (builder's, Prakalya to confirm): never a number on the item. The HSN mapping (`hsn_tax`, effective today, Asia/Kolkata) wins; only a **non-pharma** (department set and not PHARMA) item whose HSN has no mapping may carry its own `tax_rate_id`. Port: `catalog.api.TaxRateDirectory`, implemented by `taxation.service.TaxRateDirectoryService` (dependency inversion: taxation already depends on catalog).
- Other rules (builder's): PHARMA is always batch-enabled; a loose unit needs a pack unit, a different unit and a conversion (`UnitConversions.factor`); a duplicate name + pack is refused (`CATALOG_ITEM_DUPLICATE`); HSN and GST are not required at save.
- Barcodes (`BarcodeService`, `BarcodeRules`, `BarcodeRepository`, JPA flow like Brand, V202612071540): kind detected from the code: 8 / 12 / 13 / 14 digits need a right GS1 check digit (EAN-8, UPC-A, EAN-13, GTIN-14); 13 digits starting with 2 is the pharmacy's own label; other 3 to 48 of `[A-Za-z0-9._/-]` is OTHER. Unique per business ignoring case; max `meno.catalog.barcode.max-per-item` (20). Own label = `2` + 11-digit per-tenant counter (`barcode_counter`, atomic) + check digit. Endpoints: `GET /api/v1/barcodes` (q, kind, page, size <= 100), `/barcodes/kinds`, `/barcodes/lookup?code=`, `GET|POST /items/{id}/barcodes`, `POST /items/{id}/barcodes/generate`, `DELETE /items/{id}/barcodes/{barcodeId}` (audited as ITEM UPDATE / DELETE). Barcodes of a merged-away medicine move to the survivor (`ItemsMerged` listener, before commit).
- Error codes: `CATALOG_BARCODE_INVALID`, `CATALOG_DUPLICATE_BARCODE`, `CATALOG_BARCODE_NOT_FOUND`, `CATALOG_BARCODE_LIMIT`, `CATALOG_BARCODE_KIND_UNKNOWN`, `CATALOG_BARCODE_GENERATE_FAILED`, `CATALOG_DEPARTMENT_UNKNOWN`, `CATALOG_NATURE_UNKNOWN`, `CATALOG_CLASS_NOT_FOUND`, `CATALOG_ITEM_BATCH_REQUIRED`, `CATALOG_ITEM_TAX_FROM_HSN`, `CATALOG_ITEM_OWN_GST_NOT_ALLOWED`, `CATALOG_ITEM_UNIT_PACK_REQUIRED`, `CATALOG_ITEM_UNIT_SAME`, `CATALOG_ITEM_UNIT_NO_CONVERSION`, `CATALOG_ITEM_DUPLICATE`.
- Not built: editing the new fields after creation (the Edit medicine PUT is unchanged); CAT-27, PRC-12, PRC-13; CAT-10, CAT-13, CAT-23, CAT-24, INT-10 to INT-12 (rules / licensing pending); INV-14; structured composition and brand links; "GST required before sale"; Idempotency-Key on create (unique name + pack and code checks stop a replay).

## Built so far (P3, Medicine import, Hub BE #1080, 02-12-2026)
- No table changes. `catalog` now depends on `imports::api` (one-way; `imports` knows nothing of medicines). Allowed dependencies: audit::api, tenancy::api, imports::api.
- `ItemFieldRules` (domain): the single source of the medicine field limits, patterns and messages. The Edit medicine request and the import use it, so a value is accepted or
  refused the same way in both, with the same messages.
- `ItemCreateService`: **the first way a medicine is added** (the Add medicine page doesn't exist yet and will call it). Code must be free (409
  CATALOG_ITEM_CODE_TAKEN), stores the item (source MANUAL, active) and audits CREATE ITEM with its values. It does **no permission check** on purpose: the caller checked
  `catalog.item.manage` (the Import centre does at upload and approve; the worker thread has no sign-in of its own).
- `ItemImportHandler` (`type` = `items`, label Medicines, permission `catalog.item.manage`): columns name (the only required one), code, printName, brand, genericName, composition,
  manufacturerName (column "Manufacturer"), dosageForm, packType, packQuantity, packLabel, schedule, rxRequired, hsnCode. Rules = the Edit form's (`ItemFieldRules` through Bean Validation,
  schedule from the platform list, pack quantity above zero) plus the import's own, all **builder's choices, Prakalya to confirm**:
  - ⚠ only the name is required (like the form); schedule and Rx stay empty until a pharmacist confirms (catalog rule 2 wants them before a sale; the import does not guess);
  - ⚠ no unit or category column: the `item` table has no such fields yet (CAT-25); they join when the table does;
  - ⚠ duplicate = same code (ignoring case) when the row has one, else same name (ignoring case and extra spaces) + pack type + pack quantity + pack label, against the pharmacy's medicines and
    against earlier rows of the same file; there is no name rule on `item` itself, this is only what the import calls "the same medicine"; no update mode, a duplicate is an error row;
  - ⚠ manufacturer: must already exist (name, any case) and be active, unlike Edit medicine which adds one on the fly; schedule must be on the list; nothing is created silently;
  - ⚠ HSN: shape only (4 / 6 / 8 digits); whether it exists in the tax tables waits for the taxation lookup (`taxation.api` is empty);
  - ⚠ Rx required accepts yes / no / true / false / y / n / 1 / 0 in any case; items are created active with source MANUAL (no import source value, so `ck_item_source` is untouched).

## Built so far (P3, Master bulk update, Hub BE #1088, 03-12-2026)
- `V202612031300__catalog_bulk_update_job.sql` (`bulk_update_job`, see DATA_MODEL.md) and `V202612031301__catalog_bulk_update_permissions.sql`: `catalog.bulk.update` (OWNER, INVENTORY_MANAGER:
  preview, create, list, read) and `catalog.bulk.approve` (OWNER: approve, reject). Audit gained entity BULK_UPDATE_JOB, action REJECT and `AuditRecorder.recordAll` (one batched insert).
- Code: `domain/BulkItemField` (the ONE allow-list: `hsnCode`, `brand`, `dosageForm`), `domain/BulkItemChanges` (1..3 fields, one new value each; values checked with the exact `ItemFieldRules.Fields`
  constraints of the Edit medicine form, before trimming; blank / null clears, all three columns are nullable), `service/BulkUpdateService`, `service/BulkUpdateProperties`
  (`meno.catalog.bulk-update.*`: `approval-threshold` 50, `max-rows` 5000, `batch-size` 500, `sample-size` 20, `job-prefix` BU, `job-digits` 6), `domain/BulkUpdateJob` + `repository/BulkUpdateJobRepository`, `web/BulkUpdateController`.
  The Medicine list's filter validation moved to `ItemListService.filter(...)`, shared with the list.
- `POST /api/v1/bulk-updates/preview` `{entity:'ITEM', filter:{q,manufacturerId,dosageForm,schedule,status}, changes:{hsnCode?,brand?,dosageForm?}}` -> 200 `{affectedCount, unchangedCount, approvalRequired, threshold, maxRows, sample[first N by name: id,name,code,before,after]}`, writes nothing.
  `POST /api/v1/bulk-updates` (same + `expectedCount` = the previewed affectedCount) -> 201 job (ETag = version): APPLIED at once when affectedCount <= threshold, else PENDING_APPROVAL (nothing changed).
  `GET /api/v1/bulk-updates?status&page&size` (page envelope, newest first, default size 20, max 100), `GET /{id}`, `POST /{id}/approve` and `POST /{id}/reject` `{reason?}` (If-Match = job version; 428 without it).
- Rules (mine, **Prakalya to confirm**):
  1. Medicines only (`entity` must be ITEM, else 422 BULK_ENTITY_NOT_SUPPORTED); parties have no editable fields yet. Rack, reorder level and price list belong to a branch or a list and have their own pages; a salesman belongs to a customer.
  2. Changeable: HSN code, brand, dosage form, category (by name, a sub-category as "Parent > Name"; CATALOG_CATEGORY_NOT_FOUND) and maximum discount % (0 to 100; 422 CATALOG_DISCOUNT_ORDER_INVALID when a matched medicine's usual sale discount is above it). Regulatory fields (schedule, Rx required, manufacturer, name, code) and `active` are NOT bulk-editable (422 BULK_FIELD_NOT_ALLOWED); change them on the Edit medicine page.
  3. Filter = the Medicine list's (same 400s); status defaults to ACTIVE. More than `max-rows` matched medicines is 422 BULK_TOO_MANY.
  4. `affectedCount` counts only medicines that would really change (`unchangedCount` already hold the value). 0 to change is 422 BULK_NOTHING_TO_CHANGE.
  5. If the live count differs from `expectedCount` at create: 409 BULK_SELECTION_CHANGED, nothing written.
  6. Above the threshold the job waits PENDING_APPROVAL. A DIFFERENT person with `catalog.bulk.approve` approves or rejects it (422 BULK_SELF_APPROVAL_NOT_ALLOWED for the creator). Approve re-checks the live count under row locks and applies everything in one transaction;
     if the count changed it answers 409 BULK_SELECTION_CHANGED and the job STAYS pending (it can be rejected and started again; it is never set to FAILED). A tenant with a single owner therefore cannot approve a large job until a second person holds `catalog.bulk.approve`.
  7. Applying is batched (`batch-size` medicines per UPDATE, rows locked first, ordered by name then id), each changed medicine gets version + 1 and `updated_by`; audit: one UPDATE ITEM entry per medicine with only the changed fields ("Bulk update BU-000012 changed HSN code of …") written in batches, plus job entries CREATE, APPROVE, REJECT (entity BULK_UPDATE_JOB).
  8. Jobs are never deleted; APPLIED and REJECTED jobs never change (trigger). No `Idempotency-Key` yet (the platform has no idempotency filter outside sign-up); the `expectedCount` check and the job number make an accidental double click an error or a visible second job, not a silent double change.
- Error codes (new): BULK_FIELD_NOT_ALLOWED, BULK_ENTITY_NOT_SUPPORTED, BULK_NOTHING_TO_CHANGE, BULK_TOO_MANY (422), BULK_SELF_APPROVAL_NOT_ALLOWED (422), BULK_SELECTION_CHANGED, BULK_JOB_NOT_PENDING (409), BULK_JOB_NOT_FOUND (404, also another tenant's job); value errors are COMMON_VALIDATION_FAILED with `errors[].field` = `changes.<name>`.
- Not built: parties, the page itself (frontend), CSV selection of medicines, undo of an applied job (make a new bulk update back), notification to approvers.

## Built so far (P3, Discontinued items, Hub BE #1086, 03-12-2026)
- `V202612031100__catalog_item_discontinuation.sql`: `item` gains `discontinued_at` (date), `discontinued_reason` (text) and `replacement_item_id`
  with CHECKs and a same-tenant composite foreign key (see DATA_MODEL.md; it adds `unique (id, tenant_id)` named `uq_item_id_tenant`), plus the
  permission `catalog.item.discontinue` for OWNER, INVENTORY_MANAGER and PHARMACIST (the page's roles OW IM PH). Reading the page's list needs the
  existing `catalog.item.view`.
- `GET /api/v1/items/discontinued?q&page&size` (page envelope; the flagged medicines: id, code, name, manufacturer, `active`, `discontinuedAt`,
  `reason`, `replacement{id,name}`, `version`; newest date first, then name; q = the Medicine list's search, 2+ letters),
  `PUT /api/v1/items/{id}/discontinuation` (`{ discontinuedAt, reason, replacementItemId? }`, sets or changes; `If-Match` = version; answers with the
  medicine and its new ETag) and `POST /api/v1/items/{id}/resume` (clears the three values; `If-Match`). The Medicine list rows carry
  `discontinued: boolean`; the medicine detail carries `discontinuedAt`, `discontinuedReason` and `replacement{id,name}`.
  `ItemDiscontinuationService` + `DiscontinuationRules` (domain) + `ItemRepository` / `ItemSpecifications`.
- Rules (mine, Prakalya to confirm): the date is required and not after today in India (IST; there is no per-tenant time zone setting yet,
  so the server's UTC date is not used); the reason is required, 3 to 200 characters after trimming, free text; a replacement is optional and must be
  another medicine of the same tenant that is active and not itself discontinued (422 CATALOG_ITEM_REPLACEMENT_INVALID, the same answer for
  itself, inactive, discontinued, unknown and another tenant's); only an active medicine can be flagged (422 CATALOG_ITEM_DISCONTINUE_INACTIVE). A
  discontinued medicine **stays active and visible** (it is a flag, not a deactivation); it keeps showing in the Medicine list and search with the
  marker. A replacement is re-checked only when it changes, so an unchanged save never fails because the replacement went inactive later. Saving the
  same values, or resuming a medicine already in use, writes no version and no audit entry. Audit: one UPDATE ITEM entry per set / change / resume
  with the changed values before and after (replacement by name); no new audit action was needed. Not built: what happens to medicines whose
  replacement is discontinued later (the replacement is shown as it was chosen), a "discontinued" filter on the Medicine list.
- **Seam for later modules** (`catalog.api.CatalogFacade.isDiscontinued(itemId)`, tenant from the request, false for an unknown medicine): **purchase,
  purchase order and sale MUST refuse a discontinued medicine** once they exist (error code `CATALOG_ITEM_DISCONTINUED`, BACKEND_IMPLEMENTATION.md);
  nothing blocks yet because those modules do not exist. **Returns** are allowed or refused by a tenant setting that is not defined yet (CAT-28
  "returns allowed per setting"): when the returns module is built, add the setting to `tenant_setting` and ask Prakalya for its default.

## Built so far (P3, Item merge, Hub BE #1084, 03-12-2026)
All rules here are **mine, Prakalya to confirm** (no business rule for CAT-11 exists in `docs/`).
- `V202612031000__catalog_item_merge.sql`: `item` gains `merged_into_id`, `merged_at`, `merged_by`; `unique (id, tenant_id)`; composite FK
  `(merged_into_id, tenant_id)` -> `item (id, tenant_id)` (same tenant by construction); CHECK `merged_into_id <> id`; CHECK a merged item has
  `merged_at` and is inactive; permission `catalog.item.merge` (OWNER, INVENTORY_MANAGER; BRANCH_MANAGER can edit but not merge).
- `POST /api/v1/items/merge` body `{keepId, mergeId, keepVersion, mergeVersion}` (`catalog.item.merge`) -> 200 `{item: <survivor ItemDetail>, mergedId}`, `ETag` = the
  survivor's new version. `ItemMergeService` (one transaction, rows locked `for update` in id order so opposite merges can't deadlock), `ItemMergeRules`
  (domain, pure). Not an `Idempotency-Key` endpoint: it is neither money nor stock, and a replay answers 409 (stale versions) / 422 (already merged).
- Rules (checked in this order): keepId != mergeId (422 CATALOG_ITEM_MERGE_SAME); both exist in this tenant (404 CATALOG_ITEM_NOT_FOUND, also another tenant's); neither
  already merged (422 CATALOG_ITEM_MERGE_ALREADY_MERGED); both active (422 CATALOG_ITEM_MERGE_INACTIVE); both versions current (409 COMMON_VERSION_CONFLICT); same
  manufacturer (by id), dosage form (ignoring case and extra spaces) and schedule, unset only equals unset (422 CATALOG_ITEM_MERGE_MISMATCH, the message and one
  `errors[]` entry per differing field: `manufacturer`, `dosageForm`, `schedule`, code `MERGE_MISMATCH`).
- Effect: the merged-away item is **never deleted**: `is_active = false`, `merged_into_id` = survivor, `merged_at`, `merged_by`, version + 1; name, code and all other
  values are untouched (history). The survivor's version also goes up (so a stale form of it can't be saved over the merge); its values are not changed (no field copying, no
  summing; there is nothing to move yet). Final: no unmerge endpoint.
- A merged item stays readable: `GET /api/v1/items/{id}` returns `mergedIntoId`, `mergedIntoName`, `mergedAt` (null otherwise). `PUT /api/v1/items/{id}` on it is
  409 CATALOG_ITEM_MERGED (so it can't be edited or reactivated). Lists/export are unchanged: a merged item is just inactive (default list `ACTIVE` hides it, `INACTIVE` shows
  it); the list rows don't carry the merge fields. The import's duplicate checks (`codeTaken`, `namePackTaken`) don't look at `is_active`, so a merged item's code and name stay
  taken and a re-import can't resurrect it (checked, no change needed).
- Audit: new `AuditAction.MERGE` ("Merged"); two `ITEM` entries, on the merged-away item (before `active true, mergedIntoId null`, after `active false, mergedIntoId <survivor>`) and on
  the survivor (after `mergedFromId`). Both show in the medicine's history.
- **For later modules (stock, batches, prices, purchase, sales, barcodes, substitutes):** nothing references `item` yet. When one does, it MUST listen to `ItemsMerged`
  (`@TransactionalEventListener(phase = BEFORE_COMMIT)`, so it commits with the merge) and re-point its rows from `mergedId` to `keepId`, and must refuse to use an item with
  `merged_into_id` set. Do not add the listener to `catalog`; each module owns its tables (`catalog` is not allowed to call them).
- Not built: the Item merge screen (frontend), unmerge, merging medicines that differ (manufacturer / dosage form / schedule), copying data from the duplicate to the survivor.

## Built so far (P3, Medicine export, Hub BE #1082, 03-12-2026)
- `V202612030900__catalog_item_export.sql`: permission `catalog.item.export` ("Download the medicine list as a file"; OW IM, the page's roles
  in PAGES.md; branch manager and pharmacist see the list but cannot take the whole master out as a file). No table changes.
- `GET /api/v1/items/export?q&manufacturerId&dosageForm&schedule&status` (`ItemExportService`, called from `ItemExportController`): the same filters
  and the same validation as the list (`ItemListService.filter`, so a file holds what the filtered list shows), no paging. `200 text/csv;charset=UTF-8`,
  `Content-Disposition: attachment; filename="medicines-yyyyMMdd.csv"` (date = the India day for now, from the injected `Clock`; no tenant time-zone
  setting exists yet), `Cache-Control: no-store`. Sorted by name then id (also with a search; the list's "starts with first" order is not used, so
  batches never overlap). Rows are read `batch-size` at a time (`ItemRepository.findRange`) and written straight to the response in the request thread
  (the tenant is a thread-local), so memory is one batch, not the list.
- Cap: more than `meno.catalog.export.max-rows` (50,000) medicines is `422 CATALOG_EXPORT_TOO_LARGE` before the first byte, asking the person to narrow
  the filters. Both limits are configuration (`ItemExportProperties`, `MENO_CATALOG_EXPORT_MAX_ROWS` / `_BATCH_SIZE`).
- File format (`MedicineCsv`): UTF-8 **with** a byte-order mark (Excel opens it correctly and shows accented / Indic text instead of guessing a legacy code
  page), RFC 4180 quoting, CRLF lines, and CSV-injection safety: a cell starting with `=`, `+`, `-`, `@`, tab or CR gets a leading apostrophe (the same
  rule as the import's error file; duplicated because modules may not use each other's domain classes). `format=XLSX` gives a real
  Excel workbook (`MedicineXlsx`, Apache POI streaming, already a dependency): one sheet, every cell text, no apostrophes.
- **Columns: the import's, defined once.** The Medicine import (PLT-16, `ItemImportHandler.columns()`) already exists, so the export takes its column list
  and labels as they are: Medicine name, Code, Print name, Brand, Generic name, Composition, Manufacturer, Dosage form, Pack type, Pack quantity, Pack label,
  Schedule, Rx required (Yes / No / empty), HSN code. The header row is the import's *labels*, which the import also matches, so a downloaded file can be
  edited and imported again; adding a column to the import without a value for it in `ItemExportService.cells` fails loudly. Builder's choices, Prakalya
  to confirm: (1) there is no "active" column, because the import has none and always creates active medicines (the status filter decides what the file
  holds); (2) CSV unless `format=XLSX`; (3) an apostrophe-prefixed cell is the price of formula safety: a medicine name that really starts with `=`, `+`, `-`
  or `@` is written with the apostrophe (re-importing it would keep it; rare, accepted).
- Audit: an export hands out the whole master, so each download writes one entry, action `EXPORT` (new `AuditAction`, shown as "Downloaded"), entity
  ITEM, summary "Downloaded the medicine list (n medicines)", the filters and row count as `after`. The count, size check and audit entry are one short
  transaction that ends before the first byte; a refused (400 / 403 / 422) request writes nothing.
- Not built: exporting other masters, a background job for very large files. The page (Hub FE) is pending.

## Built so far (P3, Rack management, Hub BE #1136, 05-12-2026)
- `V202612051100__catalog_rack.sql`: `rack(id, tenant_id, branch_id, code, name, shelf_note, is_active, audit cols, version)`; code stored upper-case (`^[A-Z0-9/-]{1,20}$`), name 1-80, note 0-200 (blank = none, no control characters, no padding), `unique (tenant_id, branch_id, code)`, composite FK to `branch (id, tenant_id)`, RLS, `(tenant_id, branch_id, is_active)` index. Code (JPA flow, like Brand): `RackController`, `RackService`, `RackRepository`, `ItemRackRepository`; branch names and existence come from `tenancy::api` `BranchDirectory`.
- Permissions (`V202612051300`, builder's choice, Prakalya to confirm): `catalog.rack.view` OWNER, BRANCH_MANAGER, INVENTORY_MANAGER, PHARMACIST; `catalog.rack.manage` OWNER, INVENTORY_MANAGER.
- `GET /api/v1/racks?branchId&q&active&page&size` (page envelope, default size 50, max 200; q over code and name, those starting with it first; sorted by branch name then code), `POST /api/v1/racks` (body `branchId, code, name, note?`; 201 + ETag), `PUT /api/v1/racks/{id}` (whole set: `code, name, note?, active`; `If-Match`; the branch never changes; an unchanged save keeps the version and writes no audit). A rack is never deleted, only made inactive (`active: false`); there are no separate activate / deactivate endpoints. Audited as `RACK` (CREATE, UPDATE with only the changed values).
- Error codes: `CATALOG_RACK_NOT_FOUND` (404, also another tenant's rack), `CATALOG_BRANCH_NOT_FOUND` (404, also another tenant's branch), `CATALOG_RACK_CODE_TAKEN` (409, code unique per branch in any case), plus `COMMON_VERSION_CONFLICT` (409), `COMMON_PRECONDITION_REQUIRED` (428), `COMMON_IF_MATCH_INVALID` (400).
- **Medicines on racks (V202612313400, 30-12-2026):** `item_rack(tenant_id, branch_id, item_id, rack_id)`, one rack per medicine and branch (primary key), the rack held to the same branch by a composite FK. `GET /racks/{id}/items`, `POST /racks/{id}/items` (1 to 200, all or nothing, moves from another rack of the branch), `DELETE /racks/{id}/items/{itemId}`, `GET /racks/of-item/{itemId}`; `itemCount` on each rack. A rack with medicines can't be made inactive (`CATALOG_RACK_NOT_EMPTY`), an inactive one takes none (`CATALOG_RACK_INACTIVE`). Other modules read codes with `BillingItems.racks`: shown in the counter search, stock list, order pick list and trip pick list (sorted by rack).
- Rules chosen by the builder, NOT confirmed (Prakalya to confirm): the code format (letters, digits, hyphen, slash, up to 20), the name and note limits, one code per branch, a rack can't change branch, inactive racks stay listed (filter `active`), who may view / manage.

## Error codes
CATALOG_MANUFACTURER_UNKNOWN, CATALOG_RX_REQUIRED_INVALID, CATALOG_ITEM_DUPLICATE (import row errors only, see `modules/imports/AGENTS.md`),
CATALOG_DUPLICATE_BARCODE, CATALOG_ITEM_INACTIVE, CATALOG_ITEM_BANNED, CATALOG_SEARCH_TOO_SHORT (400), CATALOG_SCHEDULE_UNKNOWN (400),
CATALOG_PACK_QUANTITY_INVALID (400), CATALOG_ITEM_NOT_FOUND (404, also another tenant's item), CATALOG_ITEM_CODE_TAKEN (409),
CATALOG_CATEGORY_KIND_UNKNOWN, CATALOG_CATEGORY_PARENT_INVALID (400), CATALOG_CATEGORY_NOT_FOUND, CATALOG_STORAGE_NOT_FOUND (404),
CATALOG_CATEGORY_NAME_TAKEN, CATALOG_CATEGORY_HAS_ACTIVE_CHILDREN, CATALOG_CATEGORY_PARENT_INACTIVE, CATALOG_STORAGE_NAME_TAKEN (409), CATALOG_STORAGE_RANGE_INVALID (400),
CATALOG_COMPOSITION_LINES_INVALID, CATALOG_COMPOSITION_DUPLICATE_SALT, CATALOG_COMPOSITION_UNIT_UNKNOWN,
CATALOG_COMPOSITION_STRENGTH_INVALID, CATALOG_SALT_INACTIVE (400), CATALOG_SALT_NOT_FOUND, CATALOG_COMPOSITION_NOT_FOUND (404),
CATALOG_SALT_NAME_TAKEN, CATALOG_SALT_IN_ACTIVE_COMPOSITION, CATALOG_COMPOSITION_EXISTS, CATALOG_COMPOSITION_SALT_INACTIVE (409),
CATALOG_MANUFACTURER_INACTIVE (400), CATALOG_BRAND_NOT_FOUND, CATALOG_MANUFACTURER_NOT_FOUND (404), CATALOG_BRAND_NAME_TAKEN (409),
CATALOG_COMPANY_ROLE_REQUIRED, CATALOG_GSTIN_INVALID, CATALOG_GSTIN_STATE_UNKNOWN (400), CATALOG_MANUFACTURER_NAME_TAKEN,
CATALOG_GSTIN_TAKEN, CATALOG_MANUFACTURER_HAS_ACTIVE_BRANDS (409), CATALOG_SCHEDULE_NOT_FOUND (404),
CATALOG_UNIT_NOT_FOUND (404, also another tenant's unit), CATALOG_UNIT_CODE_TAKEN, CATALOG_UNIT_NAME_TAKEN (409), BULK_* (see Master bulk update above)

CATALOG_UNIT_NOT_FOUND (404, also another tenant's unit), CATALOG_UNIT_CODE_TAKEN, CATALOG_UNIT_NAME_TAKEN (409),
CATALOG_ITEM_DISCONTINUE_DATE_FUTURE, CATALOG_ITEM_DISCONTINUE_INACTIVE, CATALOG_ITEM_REPLACEMENT_INVALID (422), CATALOG_ITEM_MERGED (409, edit of a merged medicine), CATALOG_ITEM_MERGE_SAME, CATALOG_ITEM_MERGE_INACTIVE, CATALOG_ITEM_MERGE_ALREADY_MERGED, CATALOG_ITEM_MERGE_MISMATCH (422), CATALOG_EXPORT_TOO_LARGE (422)
CATALOG_RACK_NOT_FOUND, CATALOG_BRANCH_NOT_FOUND (404), CATALOG_RACK_CODE_TAKEN, CATALOG_RACK_NOT_EMPTY, CATALOG_RACK_INACTIVE (409)

## Module rules
1. Search must use trigram index; p95 < 150 ms for 50k items.
2. Schedule and Rx flags are mandatory for medicines.
3. Never hard-delete items with stock or history — deactivate.

Also follow `backend/marunthagam-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.

- `CatalogFacade.findItem(id)` (03-12-2026, for the supplier price list): the tenant's medicine as `ItemRef(id, name, active, discontinued)`, empty for an unknown id or another tenant's. No permission check: the caller checks its own.

## Built: medicine search (Hub #491, 11-12-2026)
- `GET /api/v1/items/search?q=&limit=` (`catalog.item.view`; q 2 to 100 characters, limit 1 to 20, default 10): active medicines by name, brand, generic name, composition, code or exact barcode. Order: barcode, code, name starts with the text, name. No count query; salt synonyms and typo tolerance (POS-02) are not built.
- Measured locally on 11-12-2026 with 50,000 medicines in one business, 100 calls through MockMvc: p95 57 ms (the list `/items?q=`: 76 ms).
- **The trigram index `ix_item_search_trgm` is not used by the application role**: `LIKE` is not leakproof, so under the RLS policy PostgreSQL filters rows instead of using it. The time grows with the business's own medicine count. Check the plan again before relying on the index.

## Built: marketed by (CAT-01, Hub #171, 12-12-2026)
- `item.marketed_by` (V202612121300): the company that sells a medicine when it is not the manufacturer. Optional text, on add, edit and details. The Excel import does not carry it yet.

## Built: barcode label printing (INV-15, Hub BE #1294 / FE #1295, 14-12-2026)
- `GET /api/v1/barcodes/label-options` (`BarcodeService.labelOptions`, new permission `catalog.barcode.print`, V202612141100: OWNER, INVENTORY_MANAGER): `{sizes:[{code,label,widthMm,heightMm}], fields:[{code,label,defaultOn}], maxPerJob}`, all from configuration `meno.catalog.labels.*` (`LabelProperties`; the same for every business, nothing tenant-owned is read). Starting sizes 38 x 25, 50 x 25 and 50 x 30 mm; fields NAME, PACK, BATCH, EXPIRY, MRP, BARCODE_TEXT; `max-per-job` 200. **Builder's choices, Prakalya to confirm** (no statutory value): the sizes, the 200 limit, the field list, that a label shows only these fields, and that an unbatched label simply omits batch no, expiry and MRP.
- The screen (Print labels tab on `/masters/barcodes`) reads the medicine's barcodes (`GET /items/{id}/barcodes`), makes an own-label one with the existing `POST /items/{id}/barcodes/generate` (needs `catalog.item.manage`), and takes batch no, expiry and MRP from `GET /stock/items/{id}/batches` (`inventory.stock.view`). Printing is a read of data already on screen, so there is **no write endpoint and nothing is audited or recorded** (no print log). The printer profile (DSK-03) has only a paper size for bills and no label type or size, so label sizes come from this configuration, not from the profile.
- Barcode drawing is on the frontend (`packages/ui` `barcode.ts`): EAN-13 only for a valid 13-digit code, Code 128 (set B) for everything else (EAN-8, UPC-A, GTIN-14 and supplier codes are drawn as Code 128).
- QR labels and printing straight to an ESC/POS, TSPL or ZPL label printer (desktop app) are drawn by the web app from the same options; nothing here changed. Not built: sheets of stickers (A4 grids), a print history, per-printer label calibration.

## Built: Bundles / kits (CAT-26, Hub BE #1292, 14-12-2026) — the master only
- `V202612141000__catalog_item_bundle.sql` (`item_bundle` header + `item_bundle_line`, see DATA_MODEL.md) and `V202612141001__catalog_bundle_permissions.sql`:
  `catalog.bundle.view` / `catalog.bundle.manage` for OWNER and INVENTORY_MANAGER (PAGES.md roles OW IM). Config `meno.catalog.bundle.min-components` (2) /
  `max-components` (20) (`BundleProperties`, env `MENO_CATALOG_BUNDLE_*`). Code: `BundleRules` (domain), `BundleService`, `BundleRepository` (JPA flow, like Brand), `BundleController`.
- **Model choice (mine): a separate header + line table, not a flagged `item` row.** An item carries schedule, HSN, pack, barcodes and appears in the Medicine
  list, search, import / export and bulk update; a kit fits none of that and would need an "is bundle" flag on every one of those queries. As its own table it can
  never be a component (no nesting, no self-reference) by construction, and `item` is untouched. This replaces the planned `item_bundle(bundle_item_id, ...)`
  sketch. Cost: billing will have to look a scanned code up in `item_bundle` too (barcode / code are kept unique across both, so one scan finds one thing).
- Endpoints (all `/api/v1/item-bundles`): `GET ?q&active&page&size` (page envelope, default 25, max 100, plus `counts{active,inactive}` for the search whatever the
  `active` filter; q = name, code, barcode or a component's name, names starting with q first), `GET /options` `{minComponents, maxComponents, nameMax, codeMax}`,
  `GET /{id}` (ETag), `POST` (201 + ETag + Location; optional `Idempotency-Key`: the same key and bundle returns 200 + `Idempotent-Replayed: true`, a different bundle
  is 422 COMMON_IDEMPOTENCY_MISMATCH), `PUT /{id}` (whole set; `If-Match`), `GET /by-item/{itemId}` (active bundles using a medicine, `{itemId, items[{id,name,code}]}`).
  A bundle is `{id, code, name, barcode, active, components[{itemId, itemName, itemCode, itemActive, itemDiscontinued, qty}], updatedAt, version}`; `qty` is decimal text.
  Request: `{name, code?, barcode?, components[{itemId, qty}]}` (PUT adds `active`).
- Rules (mine, **Prakalya to confirm**; no statutory value anywhere): name 1-200, unique per business ignoring case and spaces; optional code (1-30 of `A-Za-z0-9._/-`) and
  barcode (3-48 of the same set), each unique per business ignoring case AND not equal to any medicine's code / barcode (a scan or typed code must find one thing);
  at least `min-components` and at most `max-components` different medicines, each once; qty above 0, below 100000, up to 4 decimals (text pattern, 400
  CATALOG_BUNDLE_QTY_INVALID or `COMMON_VALIDATION_FAILED` from the DTO); a component must be an **active, not discontinued** medicine of the business (unknown,
  another business's, inactive and discontinued all answer 422 CATALOG_BUNDLE_COMPONENT_INVALID); no price is stored (pricing is not built). Never deleted, only made
  inactive (`active:false`), which keeps the components for history. An **active** bundle's components may be edited (nothing is posted against bundles yet); on a save
  only NEW components are checked for being usable, so a bundle whose old component was deactivated still saves other changes and can be made inactive; making an
  inactive bundle active again checks every component. An unchanged save writes no version or audit entry (a changed component order counts as a change).
- **A medicine in an active bundle is NOT blocked** from being deactivated or discontinued (Edit medicine and Discontinued items are unchanged). Chosen: `GET
  /item-bundles/by-item/{itemId}` lists the active bundles that use it, for a warning in those screens; the bundle detail shows a component that is no longer usable
  (`itemActive` / `itemDiscontinued`). Wiring the warning into the Edit medicine / Discontinued screens is not built.
- Audit entity `ITEM_BUNDLE` ("Bundle or kit"): CREATE (all values, components as "Name x qty" text) and UPDATE (only changed values before / after).
- Error codes: `CATALOG_BUNDLE_NOT_FOUND` (404, also another business's), `CATALOG_BUNDLE_NAME_TAKEN`, `CATALOG_BUNDLE_CODE_TAKEN`, `CATALOG_BUNDLE_BARCODE_TAKEN` (409),
  `CATALOG_BUNDLE_COMPONENTS_COUNT`, `CATALOG_BUNDLE_COMPONENT_DUPLICATE`, `CATALOG_BUNDLE_COMPONENT_INVALID` (422), `CATALOG_BUNDLE_QTY_INVALID` (400),
  `COMMON_REQUEST_IN_PROGRESS` (409, the same Idempotency-Key is being saved by another request). Errors name the field in the `field` property (`components[1].itemId`).
- **Not built (said on the page):** selling a bundle, taking stock from its components at sale posting, bundle price / MRP / GST, billing and search finding a bundle,
  returns of a bundle, the warning inside Edit medicine / Discontinued items, a bundle photo or description, bundles in import / export.
## Built: price and buying defaults on Add medicine (PRC-12, PRC-13, CAT-27, Hub #180, 14-12-2026, V202612141100)
- `POST /api/v1/items` takes an optional `defaults`: purchase / sale / maximum discount %, minimum / maximum mark-up %, commission %, lead time days, up to 5 ranked preferred suppliers (`item_preferred_supplier`); `GET /items/{id}/profile` returns `defaults`. Errors `CATALOG_{PERCENT,LEAD_TIME,PREFERRED_SUPPLIER}_INVALID`, `CATALOG_DISCOUNT_ORDER_INVALID`, `CATALOG_MARKUP_ORDER_INVALID`. `catalog` depends on `party::api`.
- Stored only: billing and purchase apply none of them yet (PRC-13's "block below cost" is a ⚠ policy for billing). Builder's ranges, Prakalya to confirm: discounts and commission 0 to 100, mark-up 0 to 1000, lead time 0 to 365.
- Built later (18-12-2026, below): default warehouses (CAT-27), item photos (CAT-13), the cold-chain medicines report (INV-14). Still not built: a bundled medicine database (CAT-10: needs a written licence, R-30 / R-46; the DrugDB search-and-fill and the Import centre already cover quick item creation) and openFDA's use on a screen (INT-10 is the adapter only, CAT-21).
- Party merge (PTY-31): `CatalogPartyMergeListener` re-points `item_preferred_supplier` rows to the surviving supplier (an item that already lists the survivor keeps its list).

## PRC-06 category discount caps (Hub #200, 18-12-2026)
- `item_category.max_discount_pct` is nullable and constrained to 0–100; only `CATEGORY` rows may set it. Existing category create/edit forms and `/api/v1/item-categories` validate, audit and return the cap. A category's child group is also considered by the pricing evaluator.
- No cap is set on therapeutic classes. The evaluator is disabled by default pending business sign-off; sales posting does not yet consume it.

## Built: default warehouses, photos and the cold-chain report (Add medicine, Hub #1176, 18-12-2026)
- **Default in / out warehouse (CAT-27):** `item.default_in_warehouse_id` / `default_out_warehouse_id` (V202612182000), composite foreign keys to `warehouse (id, tenant_id)`. `POST /api/v1/items` takes them inside `defaults`; each must be an **active** warehouse of the business (`CATALOG_DEFAULT_WAREHOUSE_INVALID`, 400); `GET /items/{id}/profile` returns `defaults.defaultInWarehouse` / `defaultOutWarehouse` as `{id, name}`. `catalog` reads warehouses only through `tenancy::api` `WarehouseDirectory`. Stored only: purchase and billing do not apply them yet.
- **Photos (CAT-13, V202612182100):** `item_image` (which stored file belongs to which medicine, `position` 1 = main photo). `GET|POST /api/v1/items/{itemId}/images` (multipart field `file`; list returns the limits), `GET …/{imageId}/content`, `DELETE …/{imageId}`. JPEG or PNG found from the bytes by the files module (`purpose` ITEM_IMAGE); limits `meno.catalog.images.max-per-item` (5) and `max-bytes` (1 MB), also returned by `GET /items/add-options` (`maxImages`, `maxImageBytes`). Errors `CATALOG_IMAGE_LIMIT` (422), `CATALOG_IMAGE_NOT_FOUND`, `FILES_*`. View `catalog.item.view`, change `catalog.item.manage`; audited on the medicine (UPDATE, summary "Added / Removed a photo"). A removed photo leaves the medicine at once; its stored bytes stay until the files module can delete objects. `catalog` depends on `files::api`.
- **Cold-chain report (INV-14):** `GET /api/v1/cold-chain-items` (`catalog.item.view`): medicines whose storage condition has `cold_chain`, by condition then name, with the condition's range; `q`, `storageConditionId`, `includeInactive`, `page`, `size`. Read only, so not audited. Stock on hand and the goods-receipt check come with the inventory and purchase reports.
- Screens: Add medicine (Photos on Details, warehouses under Stock), the medicine page (photos card, warehouses on the defaults card), Medicine categories (cold-chain list under the storage conditions). Tests: `ItemImageIntegrationTest`, `ColdChainIntegrationTest`, `ItemAddIntegrationTest` (default warehouses), Playwright `item-photos`, `warehouses`.
- ⚠ Builder's choices, Prakalya to confirm: 5 photos of at most 1 MB each.

## Built: bundled medicine list as a reference provider (CAT-10, 18-12-2026)
With `MENO_MEDICINE_PROVIDER=seed` the existing search-as-you-type and pre-fill (CAT-23 / CAT-24) read the operator-loaded list (see `integrations/AGENTS.md`). `referenceId` and `GET /medicine-reference/products/{id}` accept `SEED…` ids as well as `DDID…`; an item saved from a SEED id gets `source = SEED` (`ck_item_source` now allows it) with its `source_id`. Off by default and empty: no data licence yet (R-30 / R-46), so the PR says "researched, awaiting sign-off".

## Selling a bundle (CAT-26, built 22-12-2026)
`BillingItems.searchBundles` (catalog api) lets the counter find an active bundle by name, code or barcode when every component is active and not discontinued. `GET /api/v1/pos/items` now answers `bundles` next to `items`: each with its parts (pack quantity and the medicine with its sellable batches) and `sellable` (every component has a batch holding at least one kit). Adding a kit adds one bill line per component (first-expiry batch), so posting, FEFO, stock ledger, GST per component and idempotency are the normal counter ones; the invoice has component lines, no kit line. The kit's price is the sum of its components' prices (a bundle has no price of its own). Not built: a kit line on the printed invoice, a kit price / discount, bundles in sales orders and import / export.

## Barcode management close-out (INV-15, `/masters/barcodes`, 23-12-2026)
Audit against `FEATURES.md`: INV-15 "Barcode label printing for loose / repacked items" is built end to end (label options endpoint, size and field choice, preview, browser printing; PRs #310 and #342) and CAT-04 is Implemented. QR codes and thermal-printer drivers are not part of either row (thermal sizes print through the browser's page size). This note exists so the page's Hub cards, left In progress by the reopening of 21-12-2026, can move to In review and be ticked by the merge.

## Counter lookups (CAT-21, CAT-22)
- `api.DrugReference`: US label facts by salt, through `drug_name_map` (Indian to US name). Information only: it never blocks a bill and the screen says the Indian label may differ.
- `api.UnknownBarcode`: what the reference lists know about a code no item has; the counter links to `/masters/items/new?barcode=`.

## Masters added with a medicine (Add medicine, CAT-16 / CAT-24, 23-12-2026, no DB change)
- `ItemMastersService` finds or adds, inside the `POST /api/v1/items` transaction, what the medicine names: manufacturer, marketer (`marketedBy`), brand (linked to both), and `categoryName` / `therapeuticClassName` / `packUnitName` when the matching id is not sent. With a `referenceId` it also adds the salts, and the composition when every salt has a strength in a known unit (`CompositionText`; it never guesses one). Every added row is audited; existing rows are never changed; a refused medicine leaves nothing behind.
- A named group or unit that exists but is inactive is refused: `CATALOG_CATEGORY_INACTIVE`, `CATALOG_CLASS_INACTIVE`, `CATALOG_UNIT_INACTIVE` (400). A unit name with no letter or digit: `CATALOG_UNIT_NAME_INVALID` (400).
- Builder's choice: the reference has no category of its own, so the form fills Category from its therapeutic class; the user can change it before saving. HSN, GST, schedule and Rx are still never filled.
- Medicines still don't point at a composition or brand row (text on the item).
- **Edit medicine does the same (24-12-2026):** `PUT /api/v1/items/{id}` adds the manufacturer, marketer and brand on any real change, and the salts / composition when the medicine came from the reference or `referenceId` is sent. The optional `classification` block sets category, therapeutic class and pack unit by id or by name; without it they stay as they are, so older clients can't clear them. `ItemDetail` returns `category`, `therapeuticClass`, `packUnit`.
- Builder's choice: a pack unit can be set once on Edit medicine but not changed or cleared (`CATALOG_ITEM_UNIT_FIXED`, 409), because purchases, opening stock and the HSN summary count in it. A picked reference product fills only the empty fields of an existing medicine.
- HSN dropdown: `GET /api/v1/items/hsn-codes` (`catalog.item.manage`) merges `hsn_reference` (V202612304100) with the business's mapped codes (`TaxRateDirectory.mapped`). Suggestions only; free entry stays.
