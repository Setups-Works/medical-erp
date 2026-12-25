# Module `integrations` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Features:** INT-11 / INT-12 (medicine reference, DrugDB), INT-17 (GSTIN), PLT-22 (online PIN directory, ADR-0021; online IFSC directory, ADR-0027), later INT-01 (GSP), INT-02 (WhatsApp / SMS)

## Purpose
Adapters to outside services behind ports in `integrations.api`. Other modules never call a provider directly; swapping a provider is a new adapter.

## Built so far (26-11-2026)
- `api/GstinVerifier` port (`GstinDetails`, `GstinLookupException` with NOT_FOUND / RATE_LIMITED / UNAVAILABLE).
- `gst/GstVerifyAdapter` — candidate provider from GSTIN_FETCH.md §2 (basic details, no key), 8 s timeout, provider codes → ours. Chosen by `MENO_GSTIN_PROVIDER` = `none` (default: every lookup UNAVAILABLE → manual entry) or `gstverify`. Provider **not decided** (R-31, Hub #999) ⚠: don't enable in production until it is.
- Tests: `GstVerifyAdapterTest` against a local stub server (no live calls in CI).
- `api/PincodeDirectory` port (post offices of a PIN; `PincodeLookupException` when the directory can't be reached) and `pincode/PostalPincodeAdapter` for api.postalpincode.in (`GET /pincode/{pin}`, keyless, 5 s timeout, own `User-Agent` because the service drops Java's default one; HTTP 200 with `Status: Error` = unknown PIN). Chosen by `MENO_PINCODE_PROVIDER` = `postalpincode` (default) or `none` (tests). Used by `platform` only for PINs missing from `ref_pincode`. Test: `PostalPincodeAdapterTest` (stub server).
- `api/IfscDirectory` port (bank and branch of an IFSC; `IfscLookupException` when the directory can't be reached) and `ifsc/RazorpayIfscAdapter` for ifsc.razorpay.com (`GET /{ifsc}`, keyless, 5 s timeout; HTTP 404 = unknown, an answer about another IFSC is refused). Chosen by `MENO_IFSC_PROVIDER` = `razorpay` (default) or `none` (tests). Used by `platform` only for codes missing from `ref_ifsc` (ADR-0027). Test: `RazorpayIfscAdapterTest` (stub server).
- `api/MedicineReference` port (INT-11: `search(q, limit)` → hits + notes `fuzzy` / `searchedAs` / `unitIgnored` / `ignored`, `product(id)`; `MedicineLookupException` NOT_FOUND / RATE_LIMITED (with Retry-After) / UNAVAILABLE) and `drugdb/DrugDbAdapter` (INT-12, drugdb.in `GET /v1/search?q=&limit=` and `GET /v1/products/{DDID…}`): `X-Api-Key` from `MENO_MEDICINE_API_KEY`, 5 s timeout, search never cached, product cached 1 h with ETag / `If-None-Match` (bounded), 429 → RATE_LIMITED, 403 / 5xx / timeout → UNAVAILABLE. Reply read as a tree: a new provider field never breaks it; only the form fields are kept, never the leaflet text or the catalogue (R-46). Chosen by `MENO_MEDICINE_PROVIDER` = `none` (default) or `drugdb`. Provider and paid plan **not decided** (Hub #758) ⚠: keyless access is evaluation only. Tests: `DrugDbAdapterTest` (stub server).

## Rules
1. Only the GSTIN, the PIN, the IFSC or the typed medicine search text / product id leaves Marunthagam; never personal data.
2. Keys come from Key Vault / app settings, never git.
3. Every adapter has timeouts and maps provider errors to the port's failures.

## Allowed dependencies
— (other modules depend on `integrations::api`)

## Built: openFDA drug label adapter (INT-10, Hub #1176, 18-12-2026)
`api/DrugLabelReference` port (`search(name, limit)`, `label(setId)`, `Label`, `LabelLookupException` NOT_FOUND / RATE_LIMITED / UNAVAILABLE) and `openfda/OpenFdaAdapter` for `GET https://api.fda.gov/drug/label.json?search=…&limit=…`. Reference only: never fills billing, tax or compliance fields. One reused HTTP client, 5 s timeout, optional `api_key` from `MENO_OPENFDA_API_KEY` (never git), a label cached by `set_id` for a week (the provider updates weekly), search never cached but it fills the label cache; 404 "No matches found!" is an empty search or NOT_FOUND, 429 carries Retry-After, anything else is UNAVAILABLE. Only the cleaned typed name or a `set_id` leaves Marunthagam. Chosen by `MENO_OPENFDA_PROVIDER` = `none` (default: every lookup UNAVAILABLE) or `openfda`. Test: `OpenFdaAdapterTest` against a local stub server. No screen uses it yet (CAT-21, P6).

## Built: bundled medicine list, provider `seed` (CAT-10, Hub #1176, 18-12-2026) — OFF by default, no data shipped
`seed/SeedMedicineReference` is a third `MedicineReference` provider (`MENO_MEDICINE_PROVIDER=seed`) reading `ref_medicine_seed` (V202612182200, global like `ref_pincode`: everyone reads, only the system writes). Marunthagam ships **no data** (no written licence, R-30 / R-46, confidence C): `MedicineSeedLoader` loads the operator's own CSV (`MENO_MEDICINE_SEED_FILE`, source label `MENO_MEDICINE_SEED_DATA_SOURCE`, recorded on every row) once at start-up when the table is empty, in batches, as a system load; a missing file leaves the list empty (the form says "reference unavailable" and works by hand). `MedicineSeedParser`: header `name, composition, dosage_form, manufacturer, pack_type, pack_quantity, packaging, mrp` (also reads price, manufacturer_name, pack_size_label, short_composition1/2; drops discontinued rows; skips and counts rows with no name, a negative price or a pack quantity of zero or less); ids `SEED` + 12 hex of a hash of name + manufacturer + packaging, so a reload keeps ids. Search: names starting with the typed text first, then names and compositions containing it. Tests: `MedicineSeedParserTest`, `MedicineSeedIntegrationTest` (provider seed, synthetic CSV).
