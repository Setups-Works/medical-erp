# Test cases: master forms (supplier, customer, product)

Source of the fields: [MASTER_FIELDS.md](../../product/MASTER_FIELDS.md). Rules: [VALIDATION_AND_BUSINESS_RULES.md](../../architecture/VALIDATION_AND_BUSINESS_RULES.md) §4. Format follows [TEMPLATE.md](TEMPLATE.md), one row per case. Hub task: #804 (QA, Ashok). Features: PTY-01…03, PTY-15…30, CAT-01…06, CAT-14, CAT-25.

Every case starts as `Not run`. Nothing in this file has been executed. Run on staging, then set Pass / Fail (defect #, S1–S4) / Blocked and copy the totals into the sprint test report. Synthetic data only. Rows marked ⚠ in MASTER_FIELDS.md depend on an unconfirmed compliance rule: test only what the form does today and do not assert the statutory outcome.

Preconditions for all: tenant with company and branch, user with the master's create/edit permission, seeded option lists (states, PIN, IFSC, units, schedules). Type: F functional, N negative, B boundary, P permission, X cross-tenant.

## 1. Screen behaviour (all three masters, MASTER_FIELDS §0)

| ID | Title | Type | Pri | Steps | Expected | Result |
|---|---|---|---|---|---|---|
| TC-MFM-01 | Tab order | F | M | Open each new form | Party tabs: Books, Licences, Bank, Income tax, GST, Others. Product tabs: Details, Pharmacy, Pricing & tax, Stock & warehouse | Not run |
| TC-MFM-02 | Keyboard: tabs and save | F | H | `Ctrl+→` / `Ctrl+←`; edit a field and press `Ctrl+S` from a non-first tab | Moves between tabs; saves from any tab | Not run |
| TC-MFM-03 | Esc with unsaved changes | F | M | Edit a field, press `Esc` | Unsaved-changes prompt; Stay keeps data; Leave discards | Not run |
| TC-MFM-04 | Red dot on a tab with an error | N | H | Leave a required field empty on the Licences tab, go to Books, press Save | Licences tab shows a red dot; focus jumps to the first error | Not run |
| TC-MFM-05 | Save disabled until valid | N | H | Fill only some required fields on one tab | Save is disabled; enabled only when required fields of every tab are valid | Not run |
| TC-MFM-06 | Server re-validates | N | H | With a valid form, make the API reject a value (duplicate name) | Field error shown on the right field and tab; red dot appears | Not run |
| TC-MFM-07 | Repeatable cards, one primary | F | H | Add 2 contacts, 2 addresses, 2 bank accounts | Exactly one marked Primary in each list; changing it moves the mark; removing the primary forces a new choice | Not run |
| TC-MFM-08 | 1280 px and 375 px | F | M | Open each form at both widths, light and dark | No overflow; tabs reachable; Save reachable | Not run |

## 2. Supplier form (`/masters/suppliers/new`)

### 2.1 Conditional fields

| ID | Title | Type | Pri | Steps | Expected | Result |
|---|---|---|---|---|---|---|
| TC-MFM-10 | GSTIN required by GST type | F/N | H | Type Regular, then Composition, then Unregistered, then SEZ, Overseas; leave GSTIN empty each time | Required for Regular and Composition; optional for the others | Not run |
| TC-MFM-11 | Vendor name duplicate | N | H | Save "Test Distributors", then another "test distributors " | Second rejected, case-insensitive | Not run |
| TC-MFM-12 | Vendor code auto and unique | F/N | M | Leave blank; then type an existing code | Blank takes the next number-series value; duplicate rejected | Not run |
| TC-MFM-13 | Contacts: one required, mobile and email rules | B/N | H | Save with no contact; mobile `5123456789`; 9 digits; email without `@` | No contact blocks save; each bad value gives a field error; valid `9123456789` accepted | Not run |
| TC-MFM-14 | Addresses: one billing required | N | H | Add only a Shipping address; save | Blocked until a Billing address exists | Not run |
| TC-MFM-15 | State must match GSTIN state | N | H | GSTIN state code 33, address state Kerala | Error naming both states; fixing either clears it | Not run |
| TC-MFM-16 | Drug licence rows per form | F | H | Add rows for 20B and 21B with valid dates and a scan; add a row with valid-to before valid-from | Valid rows save; bad dates rejected; scan opens | Not run |
| TC-MFM-17 | Pharma supplier needs a drug licence | N | H | Vendor type Manufacturer or Distributor, no licence | Blocked; for type Other it is not required | Not run |
| TC-MFM-18 | FSSAI conditional | B | L | Enter 14 and 13 digits | 14 accepted, 13 rejected; field only asked when the supplier sells food/nutraceuticals | Not run |
| TC-MFM-19 | Bank on/off | F | H | Toggle "Add bank account?" off then on | Off: no bank validation, nothing saved. On: bank fields required (C) | Not run |
| TC-MFM-20 | Account number entered twice | N | H | Enter two different numbers | Mismatch error; paste is not blocked silently | Not run |
| TC-MFM-21 | Bank saved masked | F | H | Save then open the list and details | Shows last 4 only; edit asks for approval; change is audited | Not run |
| TC-MFM-22 | PAN rules and TDS | N | H | TDS on, PAN empty; PAN not matching GSTIN chars 3–12 | PAN required when TDS applies; mismatch error | Not run |
| TC-MFM-23 | TDS section from the API | F | M | Open the TDS section list | Options come from `tds_section`, not a fixed list ⚠ rates and thresholds not asserted | Not run |
| TC-MFM-24 | MSME choice and Udyam | F/N | M | Choose Not applicable, then Micro, Small, Medium | Choice required; Udyam number and certificate asked for Micro, Small, Medium; pattern checked ⚠ payment-limit effect not asserted | Not run |
| TC-MFM-25 | Credit days and limit | B | M | `0`, `365`, `366`, `-1`; limit with 3 decimals | 0–365 accepted; others rejected; money max 2 decimals | Not run |
| TC-MFM-26 | Percent fields | B | M | Discount, cash discount, special discount, commission: `0`, `100`, `100.01`, `10.555` | 0–100, 2 decimals | Not run |
| TC-MFM-27 | "Also a customer" | F | M | Tick it and save | Same party appears in the customer list; one ledger | Not run |
| TC-MFM-28 | Ledger auto-created | F | M | Save a supplier | Read-only ledger under Sundry Creditors shown | Not run |
| TC-MFM-29 | Opening balance Dr/Cr | B | M | Enter amount with Dr, then Cr; 3 decimals | Saved with the side; 3 decimals rejected | Not run |

### 2.2 Auto-fill

| ID | Title | Type | Pri | Steps | Expected | Result |
|---|---|---|---|---|---|---|
| TC-MFM-30 | PIN fills state, district, city | F | H | Enter a known PIN | State, district, city filled and editable | Not run |
| TC-MFM-31 | Unknown PIN | F | M | Enter a valid-shape PIN not in the directory | Message "We don't know this PIN"; city and district typed by hand; save is **not** blocked | Not run |
| TC-MFM-32 | PIN shape | B | M | `600001`, `60001`, `6000011`, `060001` | Only the first is valid | Not run |
| TC-MFM-33 | IFSC fills bank and branch | F | H | Enter a known IFSC | Bank and branch filled; not directly editable to a wrong bank | Not run |
| TC-MFM-34 | IFSC invalid | N | M | `HDFC1001234`, 10 chars | Field error each time; nothing is looked up | Not run |
| TC-MFM-34a | IFSC missing from Marunthagam's list | F | H | `KKBK0000469` with an empty IFSC list, online lookup on (ADR-0027) | Kotak Mahindra Bank, ANNA NAGAR and the address shown | Not run |
| TC-MFM-34b | IFSC nobody knows, or directory down | N | H | `KKBK0999999`; then with the directory unreachable | Warning; bank and branch become typed, required fields; saving works | Not run |
| TC-MFM-35 | GSTIN Fetch success | F | H | Fetch a test GSTIN from the verification adapter's test/sandbox | Legal name, trade name, state, address, GST status filled and marked as fetched | Not run |
| TC-MFM-36 | GSTIN Fetch failure | N | H | Fetch with the provider down, and with an unknown GSTIN | Friendly message; form stays usable; nothing partially overwritten | Not run |
| TC-MFM-37 | Cancelled GSTIN | F | M | Fetch a GSTIN that returns Cancelled | Status shown read-only; warning raised | Not run |

## 3. Customer form (`/masters/customers/new`)

| ID | Title | Type | Pri | Steps | Expected | Result |
|---|---|---|---|---|---|---|
| TC-MFM-40 | Type decides required fields | F/N | H | Switch between Retail (person), Retailer, Hospital, Clinic, Institution, Doctor | Person needs only a phone; Retailer needs drug licence and GSTIN (if registered) | Not run |
| TC-MFM-41 | Retailer vs person: fields appear and vanish | F | H | Switch type after filling licence and patient fields | Hidden fields do not block save; their values are not sent | Not run |
| TC-MFM-42 | Patient tab only for Retail | F/P | H | Open as a role with and without the health-data permission | Tab shown only for Retail and only with the permission; hidden otherwise | Not run |
| TC-MFM-43 | Patient data not in logs | N | H | Save a patient with allergies and ABHA no. | Values absent from log output and audit; consent recorded | Not run |
| TC-MFM-44 | Retailer sale after licence expiry | F | M | Retailer with an expired licence | Expiry shown and warned ⚠ blocking rule not asserted | Not run |
| TC-MFM-45 | TCS toggle | F | L | Toggle TCS | Section picked from the API ⚠ | Not run |
| TC-MFM-46 | Credit limit and days | B | M | As TC-MFM-25 | Same rules | Not run |
| TC-MFM-47 | Customer group defaults | F | M | Choose a group | Price list, discount and credit defaults copied and still overridable | Not run |
| TC-MFM-48 | Ledger under Sundry Debtors | F | M | Save | Read-only ledger shown | Not run |
| TC-MFM-49 | Walk-in is not a master | F | M | Search the customer list for a walk-in bill's buyer | Not present until "Save as customer" is chosen | Not run |

## 4. Product form (`/masters/items/new`)

| ID | Title | Type | Pri | Steps | Expected | Result |
|---|---|---|---|---|---|---|
| TC-MFM-50 | Required fields for pharma | N | H | Save a pharma item without manufacturer, composition, dosage form, pack, schedule, unit | Each missing field flagged on its tab (Details, Pharmacy) | Not run |
| TC-MFM-51 | Non-pharma item | F | M | Department OTC/FMCG or Nature = Service | Pharma-only fields not required; Service has no stock fields | Not run |
| TC-MFM-52 | Pharma is always batch-enabled | F | H | Open the toggle on a pharma item | Batch cannot be turned off | Not run |
| TC-MFM-53 | Expiry tracked and shelf life | B | M | Shelf life `0`, `1`, `-1`, `120` | Positive months accepted; invalid rejected | Not run |
| TC-MFM-54 | Name duplicate and print name default | F/N | H | Duplicate name; leave print name blank | Duplicate rejected; print name defaults to name | Not run |
| TC-MFM-55 | Image limits | B/N | L | jpg 1 MB, 1 MB + 1 byte, pdf renamed to jpg | At or under 1 MB accepted; oversize and wrong content rejected | Not run |
| TC-MFM-56 | Schedule drives prescription | F | H | Choose H, H1, X, G, NDPS, OTC | Rx-required flag follows the schedule rule table, not a code constant | Not run |
| TC-MFM-57 | Salt composition and substitutes | F | M | Add 2 salts with strengths; save; open substitutes | Repeatable; substitutes list matches composition | Not run |
| TC-MFM-58 | HSN gives GST, never typed | F/N | H | Choose an HSN; try to edit GST % | GST % and cess shown read-only from `hsn_tax` for the date | Not run |
| TC-MFM-59 | Unit conversion | F | H | Unit box → strip → tablet | Conversion applied for loose sale; missing conversion blocked | Not run |
| TC-MFM-60 | Rates vs MRP | B/N | H | Sales price = MRP, MRP+0.01; purchase rate = MRP, MRP+0.01 | Above MRP rejected | Not run |
| TC-MFM-61 | Discount allowed and maximum | B | M | `0`, `100`, `100.01` | 0–100 only; item cap and role cap, the lower one wins | Not run |
| TC-MFM-62 | Mark-up min ≤ max | N | M | Min 20, max 10 | Error on the pair | Not run |
| TC-MFM-63 | Landing cost read-only | F | M | Edit rate, freight inputs | Value recomputed, not typed; same as the golden vectors | Not run |
| TC-MFM-64 | Banned / recalled flag read-only | F | M | Open a banned item | Flag shown, not editable; sale and purchase blocked ⚠ | Not run |
| TC-MFM-65 | Rack per branch | F | L | Set a rack for branch A | Not visible as set for branch B | Not run |
| TC-MFM-66 | Barcode | F/N | M | Add a barcode; reuse it on another item | Unique; clear duplicate message | Not run |
| TC-MFM-67 | Stock tab fields | B | M | Min, max and reorder quantities `0`, `-1`, min > max | Negative and min > max rejected | Not run |

## 5. Permissions and tenant isolation

| ID | Title | Type | Pri | Steps | Expected | Result |
|---|---|---|---|---|---|---|
| TC-MFM-70 | No create permission | P | H | Open each `/new` route as a view-only user | Page or action refused; API returns 403 | Not run |
| TC-MFM-71 | Bank edit needs approval | P | H | Change bank details as a user without the approval permission | Held for approval; old value stays active | Not run |
| TC-MFM-72 | Cross-tenant | X | H | Open another tenant's supplier, customer and item id | 404 in UI and API | Not run |
| TC-MFM-73 | Audit of every save | F | H | Save, edit, deactivate each master | Audit rows with before/after | Not run |

## 6. Known gaps in this list

- GSTIN Fetch cases need the provider sandbox. The provider decision (#1000) is open, so run TC-MFM-35…37 against whatever adapter is configured and mark Blocked if there is none.
- ⚠ rows (TDS, MSME limits, expired-licence blocking, banned items) are intentionally not asserted until the rule is confirmed in `docs/compliance/COMPLIANCE.md`.
- Automated coverage already in the repo has not been mapped case by case: see §5 of [TC-VAL-validation-rules.md](TC-VAL-validation-rules.md).
