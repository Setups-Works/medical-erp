# FRS — Validation Catalogue for Masters

> **Status:** Draft for review (#479, P1) · **Owner:** Prakalya (BA / QA) · **Reviewed with:** Nitheesh (Tech Lead)
>
> **Linked features:** `PLT-01`, `PLT-22`, `AUT-06`, `CAT-01`, `CAT-02`, `PTY-01`, `PTY-02`, `PTY-03`, `PTY-04`, `PTY-15`, `PTY-18`, `PTY-20`, `PTY-22`, `PTY-23`, `GST-11`, `CMP-05`, `POS-31`, `ADM-14`
>
> **Source of truth alignment:**
> - Baseline rules & 4-layer architecture: [VALIDATION_AND_BUSINESS_RULES.md](../../architecture/VALIDATION_AND_BUSINESS_RULES.md) §2–§4
> - Master form fields: [MASTER_FIELDS.md](../../product/MASTER_FIELDS.md)
> - GSTIN verification & check character: [GSTIN_FETCH.md](../../product/GSTIN_FETCH.md) §4–§5
> - Compliance research: [RESEARCHED_ANSWERS.md](../../compliance/RESEARCHED_ANSWERS.md) (`R-04`, `R-19`, `R-30`, `R-31`)
> - Shared Zod schemas: [fields.ts](../../../packages/validation/src/fields.ts), [catalog.ts](../../../packages/validation/src/catalog.ts)
> - Backend GSTIN helper: [Gstin.java](../../../backend/marunthagam-api/src/main/java/com/setupsworks/marunthagam/common/gst/Gstin.java)

---

## 1. Screens / entry points

Every master field is validated identically across **4 layers** (UI Zod → API Bean Validation → Domain rules → PostgreSQL constraints).

| Entry point | Route / endpoint | Primary fields validated | Feature IDs |
|---|---|---|---|
| Tenant onboarding (Company & branch) | `/onboarding/company`, `/onboarding/branch` | GSTIN, PAN, DL no. + expiry, Phone, Email, PIN code | `PLT-01`, `AUT-06` |
| Supplier (vendor) master | `/masters/suppliers/new`, `/masters/suppliers/[id]` | GSTIN, PAN, DL nos. + expiry, FSSAI, Phone, Email, PIN, IFSC, Bank account, UPI, Udyam | `PTY-01`, `PTY-15`, `PTY-18`, `PTY-20`, `PTY-22`, `PTY-23` |
| Customer / Retailer master | `/masters/customers/new`, `/masters/customers/[id]` | GSTIN, PAN, DL nos. + expiry (for Retailer), Phone, Email, PIN, IFSC, Bank account | `PTY-02`, `PTY-03`, `PTY-04`, `PTY-15`, `PTY-18`, `PTY-20`, `PTY-22` |
| POS quick-add / edit customer | POS F3 → `+ New customer` (`Alt+N`) | Mobile (10 digits, unique per tenant), Name, PIN (6 digits) | `POS-31` |
| Medicine / Item master | `/masters/medicines`, `/masters/medicines/[id]` | HSN code, Item code, Name, Pack quantity, Schedule | `CAT-01`, `CAT-02` |
| Reference data directories | `/api/v1/reference/pins/*`, `/api/v1/reference/ifsc/*` | PIN code directory (India Post), IFSC directory (RBI) | `PLT-22` |
| GSTIN verification | `GET /api/v1/gstin-verifications/{gstin}` | GSTIN format, state code, PAN slice, check character | `PTY-15`, `INT-17` |

---

## 2. Fields

### 2.1 Core master identifiers (#479 scope)

| Field | Type & storage | Required | Exact validation rules | Default / normalisation | Notes & cross-field rules |
|---|---|---|---|---|---|
| **GSTIN** | `varchar(15)` | Conditional: required when GST registration type is `REGULAR`, `COMPOSITION`, or `SEZ`; optional/blank for `UNREGISTERED` | 1. Length exactly 15.<br>2. Regex: `^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$`.<br>3. Chars 1–2 must exist in `state` lookup table.<br>4. Chars 3–12 must match `PAN` regex `^[A-Z]{5}[0-9]{4}[A-Z]$`.<br>5. Char 15 must equal base-36 mod-36 check character of chars 1–14. | Trim whitespace, convert to uppercase before validation and storage. | Billing address `state_code` must equal GSTIN chars 1–2. If PAN is also entered, PAN must equal GSTIN chars 3–12. Cancelled GSTIN blocks saving an active party; Suspended saves with warning. |
| **Drug Licence (DL) no.** | `varchar(40)` (repeatable row per form) | Conditional: required for own branches (`PLT-01`), pharma suppliers (`PTY-01`), and Wholesale Retailer customers (`PTY-03`) | 1. Trimmed length 3–40 characters.<br>2. No ASCII control characters (`\u0000-\u001f`, `\u007f`).<br>3. Form type (`20B`, `21B`, `20`, `21`, `20C`, `21C`, etc.) must come from `lookup_option` (`drug_licence_form`).<br>4. `valid_to` (expiry date) is required; `valid_from ≤ valid_to`.<br>5. For active trading, `valid_to > current_date`. | Trim leading/trailing whitespace. | `⚠ VERIFY` (Pharmacist / Prakalya): state-wise DL format patterns (e.g. `TN-CHE-20B-123456` vs numeric) and whether expired DL hard-blocks or allows permissioned override on purchase/sale (`PTY-04`). |
| **Phone (Mobile, India)** | `varchar(16)` (stored E.164 `+91XXXXXXXXXX`) | Required for primary contact, user invite, and retail customer (`POS-31`) | 1. On input: strip spaces, hyphens, and leading `+91` or `0`.<br>2. Remaining 10 digits must match `^[6-9][0-9]{9}$`.<br>3. Stored as `+91` + 10 digits. | UI displays `+91` prefix; input normalised to E.164 before API/DB. | Unique per tenant for retail customers (`POS-31` offers existing customer on duplicate). `⚠ VERIFY` (Prakalya): landline STD format (`0XX-XXXXXXXX`, 10–11 digits) for optional `office_no` field. |
| **PAN** | `char(10)` | Conditional: required when TDS applies (`PTY-22`) or derived from GSTIN | 1. Length exactly 10.<br>2. Regex: `^[A-Z]{5}[0-9]{4}[A-Z]$`. | Trim whitespace, convert to uppercase. | Must equal GSTIN chars 3–12 whenever both GSTIN and PAN are present. `⚠ VERIFY` (CA): whether 4th char entity-type code (`P`, `C`, `F`, `H`, `T`, etc.) should warn if mismatched against party constitution. |
| **PIN code** | `char(6)` | Required on Billing / Branch / Shipping addresses | 1. Length exactly 6.<br>2. Regex: `^[1-9][0-9]{5}$` (cannot start with `0`).<br>3. Directory lookup: check local `pin_directory` (`PLT-22`), then India Post online API fallback (ADR-0021). | Trim whitespace; lookup auto-fills `state`, `district`, `city`. | Unknown PIN shows non-blocking hint *"We don't know this PIN"* and lets the user type city and district (saving is not blocked). Billing state must still match GSTIN chars 1–2 if GSTIN is set. |
| **HSN code** | `varchar(8)` | Required before selling/billing a medicine (`CAT-02`, `GST-11`); optional while drafting item (`CAT-01`) | 1. Digits only, length 4, 6, or 8: `^[0-9]{4}([0-9]{2}){0,2}$`.<br>2. Must exist in `hsn_tax` (effective-dated for document date) when used on an invoice. | Trim whitespace. | Per Notification 78/2020-CT (`R-04`): 4 digits if prior-year aggregate turnover ≤ ₹5 crore; 6 digits if > ₹5 crore (enforced at invoice validation `GST-11` via tenant turnover-band setting). `⚠ VERIFY` (CA): whether item master should warn or block 4-digit HSN when tenant turnover > ₹5 crore. |

### 2.2 Supporting master fields (from `VALIDATION_AND_BUSINESS_RULES.md` §4 & `MASTER_FIELDS.md`)

| Field | Type & storage | Required | Exact validation rules | Default / normalisation | Notes |
|---|---|---|---|---|---|
| **Email** | `varchar(254)` | Conditional (primary contact / user) | RFC-compliant email, max 254 chars. | Trim + lowercase. | Never logged with patient context. |
| **IFSC** | `char(11)` | Required when bank account added | Regex `^[A-Z]{4}0[A-Z0-9]{6}$`; looked up in `ref_ifsc` (`PLT-22`), then online at ifsc.razorpay.com (ADR-0027). | Trim + uppercase. | Auto-fills bank name & branch; unknown IFSC, or directory unavailable: warns and asks for bank and branch, without blocking. |
| **Bank account no.** | Encrypted string | Required when bank account added | Digits only, 9–18 digits (`^[0-9]{9,18}$`); entered twice to confirm in UI. | Trim; stored encrypted; UI displays last 4 digits only. | Changes require maker-checker approval (`PTY-20`). |
| **UPI ID** | `varchar(320)` | Optional | Regex `^[a-zA-Z0-9.\-_]{2,256}@[a-zA-Z]{2,64}$`. | Trim. | Used for payment QR on invoices (`DOC-07`). |
| **FSSAI licence no.** | `char(14)` + date | Conditional (food/nutraceutical suppliers) | Exactly 14 digits (`^[0-9]{14}$`); expiry date required when set. | Trim. | — |
| **Udyam (MSME) no.** | `varchar(19)` | Conditional (when MSME = Micro/Small/Medium) | Regex `^UDYAM-[A-Z]{2}-[0-9]{2}-[0-9]{7}$`. | Trim + uppercase. | Triggers MSME payment-due warning (`PTY-23`). |
| **Name (Business / Item)** | `varchar(200)` | Required | Trimmed length 1–200; no control chars (`[^\u0000-\u001f\u007f]`). | Trim. | Duplicate check case-insensitive per tenant. |
| **Name (Person)** | `varchar(100)` | Required | Trimmed length 1–100; no control chars. | Trim. | — |
| **Item code** | `varchar(30)` | Optional (auto-series if blank) | Regex `^[A-Za-z0-9/_-]{0,30}$`. | Trim. | Unique per tenant (`CATALOG_ITEM_CODE_TAKEN`). |
| **Pack quantity** | `numeric(14,3)` | Optional on draft, required for stock/sale | `> 0`, max 11 integer digits + max 3 decimals (`^\d{1,11}(\.\d{1,3})?$`). | String in UI; `BigDecimal` in API. | Must match unit conversion rules. |

---

## 3. Rules & calculations

1. **GSTIN check-character algorithm** (`Gstin.java`, `fields.ts` `gstinCheckChar`, `GSTIN_FETCH.md` §4):
   - Map chars 1–14 using Base-36 (`0–9` → `0–9`, `A–Z` → `10–35`).
   - Multiply each value by alternating weight `1` (even 0-based index) and `2` (odd 0-based index).
   - For each product, add quotient and remainder modulo 36: `sum += floor(product / 36) + (product % 36)`.
   - Check index = `(36 - (sum % 36)) % 36`; char 15 must equal `BASE36[checkIndex]`.
2. **Pre-provider gate**: All 4 GSTIN checks (pattern, state code in `state`, PAN pattern in chars 3–12, check character) MUST pass in both Zod and Bean Validation before any external GSTIN provider call (`INT-17`).
3. **No hard-coding** (`VALIDATION_AND_BUSINESS_RULES.md` §3):
   - State codes come from `state` table (`tenancy`), never a hardcoded list.
   - Drug licence form types come from `lookup_option` (`tenancy.api.LookupLists`).
   - HSN → GST rate mappings come from `hsn_tax` (`taxation`), effective-dated on the document date.
   - Near-expiry / DL-expiry warning thresholds (e.g. 30/15/7 days) come from `tenant_setting` (`tenancy.api.SettingsFacade`).
4. **Cross-field invariants**:
   - `GSTIN[0..1]` == `billing_address.state_code` (when both present).
   - `GSTIN[2..11]` == `pan` (when both present).
   - `drug_licence.valid_from <= drug_licence.valid_to`.

---

## 4. States & transitions

### 4.1 Party GSTIN verification status (`PTY-15`)

```mermaid
stateDiagram-v2
    [*] --> UNVERIFIED : Manual entry
    UNVERIFIED --> ACTIVE : Fetch returns Active
    UNVERIFIED --> SUSPENDED : Fetch returns Suspended (warn)
    UNVERIFIED --> CANCELLED : Fetch returns Cancelled (block active save)
    ACTIVE --> SUSPENDED : Re-fetch / portal update
    ACTIVE --> CANCELLED : Re-fetch / portal update
    SUSPENDED --> ACTIVE : Re-fetch Active
    SUSPENDED --> CANCELLED : Re-fetch Cancelled
```

### 4.2 Drug licence status (`PTY-04`, `CMP-05`)

```mermaid
stateDiagram-v2
    [*] --> VALID : valid_to > today + warn_days
    VALID --> EXPIRING_SOON : today < valid_to <= today + warn_days (30/15/7d)
    EXPIRING_SOON --> EXPIRED : valid_to <= today
    EXPIRED --> VALID : Renewed (new valid_to > today + warn_days)
```

---

## 5. Permissions

| Action | Permission string | Default roles |
|---|---|---|
| Create / edit supplier master & licences | `party.supplier.create` / `party.supplier.update` | Owner, Purchase Manager, Accountant |
| Create / edit customer master & licences | `party.customer.create` / `party.customer.update` | Owner, Billing Manager, Salesman (retail quick-add) |
| Verify GSTIN via provider (`PTY-15`) | `party.supplier.create` or `party.customer.create` | Same as party create |
| Approve bank detail change (`PTY-20`) | `party.bank.approve` | Owner, Accountant |
| Create / edit medicine master (`CAT-01`) | `catalog.item.create` / `catalog.item.update` | Owner, Pharmacist, Inventory Manager |
| Override expired DL warning (`⚠ VERIFY`) | `compliance.licence.override` (if override permitted) | Owner, Pharmacist |

---

## 6. Errors & messages

All API validation failures return RFC 9457 Problem Details with `errors: [{ field, code, message }]` (all field errors at once).

| Code | HTTP | When | User message |
|---|---|---|---|
| `PARTY_GSTIN_INVALID` | 422 | Fails format, state code, PAN slice, or check character | `"Enter the 15-character GSTIN, for example 33AAJCN0778N1ZZ."` / `"This GSTIN has a typing mistake: the last character doesn't match."` |
| `PARTY_GSTIN_STATE_MISMATCH` | 422 | GSTIN chars 1–2 ≠ billing address state | `"The GSTIN state code doesn't match the billing address state."` |
| `PARTY_GSTIN_PAN_MISMATCH` | 422 | PAN ≠ GSTIN chars 3–12 | `"PAN must match characters 3–12 of the GSTIN."` |
| `PARTY_GSTIN_CANCELLED` | 422 | Saving an active party with Cancelled GSTIN | `"This GSTIN is cancelled on the GST portal and cannot be used for an active party."` |
| `PARTY_GSTIN_NOT_FOUND` | 404 | Provider reports unknown GSTIN | `"The GST portal doesn't know this GSTIN."` |
| `PARTY_GSTIN_RATE_LIMITED` | 429 | Tenant or provider lookup limit hit | `"Too many lookups. Try again in a minute."` |
| `PARTY_GSTIN_SERVICE_UNAVAILABLE` | 503 | Provider timeout / 5xx | `"Couldn't verify now. Enter the details by hand."` |
| `PARTY_INVALID_PAN` | 422 | Fails `^[A-Z]{5}[0-9]{4}[A-Z]$` | `"Enter a 10-character PAN, for example AAAAA0000A."` |
| `PARTY_INVALID_PHONE` | 422 | Not 10 digits starting 6–9 after normalisation | `"Enter a 10-digit mobile number starting with 6, 7, 8 or 9."` |
| `PARTY_DUPLICATE_MOBILE` | 409 | Retail customer mobile already exists in tenant | `"A customer with this mobile number already exists."` |
| `PARTY_INVALID_PIN` | 422 | Fails `^[1-9][0-9]{5}$` | `"Enter a 6-digit PIN code."` |
| `PARTY_INVALID_DRUG_LICENCE` | 422 | Length not 3–40, invalid form, or `valid_to <= valid_from` | `"Enter a valid drug licence number (3–40 characters) and expiry date."` |
| `PARTY_DRUG_LICENCE_EXPIRED` | 422 | Trading with party whose DL is expired (`PTY-04`) | `"This party's drug licence expired on <date>."` |
| `CATALOG_INVALID_HSN` | 422 | Not 4, 6, or 8 digits | `"HSN codes have 4, 6 or 8 digits."` |
| `TAXATION_HSN_NOT_FOUND` | 422 | HSN not in `hsn_tax` on document date | `"No GST rate is configured for HSN <code> on this date."` |
| `CATALOG_ITEM_CODE_TAKEN` | 409 | Duplicate item code in tenant | `"This item code is already in use."` |

---

## 7. Edge cases

1. **Offline desktop (`apps/desktop`)**:
   - Local Zod + SQLite constraints still enforce format/check-digit/required rules offline.
   - Online GSTIN fetch (`PTY-15`) and online PIN (`ADR-0021`) and IFSC (`ADR-0027`) fallbacks are disabled with *"Needs internet"*; manual entry is never blocked.
2. **Unknown PIN code**:
   - If a valid 6-digit PIN (`^[1-9][0-9]{5}$`) is not found in `pin_directory` or India Post, UI shows *"We don't know this PIN"* and allows manual `city` and `district` entry (state still required and must match GSTIN state if GSTIN is set).
3. **Provider downtime (`PTY-15`)**:
   - Saving a supplier or customer never depends on the GSTIN verification provider (`GSTIN_FETCH.md` §1).
4. **Multi-company / multi-branch (`PLT-02`)**:
   - Each company in a tenant can have its own GSTIN and PAN; each branch has its own Drug Licence numbers and expiry dates.
5. **Dual-role party (`PTY-25`)**:
   - A party marked both Supplier and Customer validates against the union of required rules (e.g. wholesale DL + GSTIN).

---

## 8. Reports

| Report / Check | Purpose | Feature ID |
|---|---|---|
| **Data Health Check** | Flags items without HSN, parties with invalid/missing GSTIN or expired DL, duplicate party names/mobiles | `ADM-14` |
| **Drug Licence Expiry Alerts** | Lists own branches, suppliers, and retailers with DL expiring within 30 / 15 / 7 days or already expired | `CMP-05`, `PTY-04` |

---

## Prescription records (`CMP-03`, `SEC-17`)

| Field | Type & storage | Required | Exact validation rules | Default / normalisation | Notes |
|---|---|---|---|---|---|
| Branch | UUID FK to same-tenant `branch` | Yes | Must be a branch the signed-in user can use; tenant is from the token | None | RLS plus composite tenant FK |
| Schedule | `lookup_option` code (`drug_schedule`) | Yes | Must be an active schedule code returned by `/prescriptions/options` | Upper-case code | No schedule list is hard-coded in the UI |
| Patient name | Encrypted text, max 120 chars | Yes | Trimmed length 1–120 | Trim surrounding whitespace | Never returned in list, audit detail, or logs; details require an access purpose |
| Prescription number | Vault record metadata, max 80 chars | No | If supplied, trimmed length 1–80 | Trim surrounding whitespace | Searchable on the list; no patient name search |
| Prescription date | Date | No | ISO `yyyy-MM-dd` | None | Retention start trigger is unresolved; do not calculate a deletion date |
| Invoice reference | UUID + number snapshot | No | Both must be present or both absent; number max 40 chars | Trim surrounding whitespace | Sales API/table is not built yet; cross-reference existence remains a documented integration gap |
| Access purpose | Closed code from `/prescriptions/options` | Required for list, detail, and attachment reads | `DISPENSING`, `CUSTOMER_REQUEST`, `LEGAL_INSPECTION`, `PHARMACY_AUDIT`, or `OTHER` | Upper-case code | Actor, tenant, record, purpose, and timestamp are logged; free-text reasons are not accepted |
| Attachment | Encrypted bytes | Yes when uploaded | Content-sniffed PDF, JPEG, or PNG; non-empty; no larger than configured `MENO_COMPLIANCE_VAULT_MAX_FILE_BYTES` | Client MIME and filename are ignored | Stored name is generic so filenames cannot leak patient details |
| Tenant legal hold | Boolean in tenant vault policy | Yes (default false) | Boolean only | False | Owner permission required to change |

Retention years are copied from the tenant's `schedule_rule.retention_years`; null means not configured. Values in [`examples/prescription-retention.placeholders.json`](../../compliance/examples/prescription-retention.placeholders.json) are research placeholders only, not tenant defaults. The start trigger and exceptions are open; automatic deletion is excluded until R-09 is confirmed.

## 9. Open questions (`⚠ VERIFY`)

| # | Question | Who confirms | Target phase |
|---|---|---|---|
| 1 | Do any states require a strict state-specific Drug Licence number regex, or should DL remain trimmed 3–40 chars + form type (`20B`, `21B`, etc.)? | Pharmacist + Prakalya | P2 |
| 2 | When a supplier or retailer DL is expired, should purchase/sale posting hard-block or allow a permissioned override with reason (`PTY-04`)? | Pharmacist + Nitheesh | P2 / P5 |
| 3 | Should `office_no` (landline) accept STD format (`0XX-XXXXXXXX`, 10–11 digits) in addition to 10-digit mobile? | Prakalya | P2 |
| 4 | Should PAN 4th character (entity type: `P`, `C`, `F`, `H`, `T`, etc.) trigger a soft warning when it disagrees with party constitution? | CA | P2 |
| 5 | Should item master (`CAT-01`) warn or block saving a 4-digit HSN when the tenant's prior-year turnover is > ₹5 crore (Notification 78/2020-CT), or only enforce at invoice posting (`GST-11`)? | CA | P2 / P3 |
| 6 | Confirm GSTIN verification provider, SLA, rate limits, and 24 h cache TTL (`R-31`, `GSTIN_FETCH.md`). | Nitheesh + Jeeva | P2 |
