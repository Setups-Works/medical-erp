# Test cases: validation rules (P2 Masters)

Source of the rules: [VALIDATION_AND_BUSINESS_RULES.md](../../architecture/VALIDATION_AND_BUSINESS_RULES.md) §2, §4, §5 and the FRS catalogue. Format follows [TEMPLATE.md](TEMPLATE.md), one row per case. Hub task: #520 (QA, Ashok). Features: PLT-02/03/05/13, CAT-01…04/06/14, PTY-01/02/03/05/10, `files`.

**How to use.** For each case, check the rule at all four layers where it applies: UI (Zod), API (Bean Validation, call the endpoint directly and skip the UI), domain, PostgreSQL. A rule that only fails in the UI is a defect (rule: the UI is never the only check). All test data is synthetic. GSTINs, PANs and licence numbers below follow the *pattern* only; use values that pass the check digit when the case says "valid".

**Result column.** Every case starts as `Not run`. Fill it with Pass / Fail (defect #, severity S1–S4) / Blocked after a run on staging, and copy the totals into the sprint test report. Nothing in this file has been executed yet.

Priority: H high, M medium, L low. Type: F functional, N negative, B boundary, P permission, X cross-tenant.

## 1. Cross-cutting rules (VALIDATION §2)

| ID | Title | Type | Pri | Steps and test data | Expected | Result |
|---|---|---|---|---|---|---|
| TC-VAL-01 | All field errors returned at once | N | H | POST an item with name empty, HSN `12`, MRP `-1` directly to the API | 400 Problem Details; `errors[]` has one entry per bad field, each with `field`, `code`, `message` | Not run |
| TC-VAL-02 | Stable error codes, no internals | N | H | Trigger a duplicate party name and a bad GSTIN | Codes such as `PARTY_INVALID_GSTIN`; no stack trace, SQL text or class name in the body | Not run |
| TC-VAL-03 | UI cannot be the only check | N | H | Take a form that blocks a bad value in the UI; send the same value with curl | API rejects it with the same rule and the same field name | Not run |
| TC-VAL-04 | Path id and query param validation | N | M | GET `/api/v1/items/not-a-uuid`; list with `page=-1`, `size=100000` | 400 (not 500); size capped by the API limit | Not run |
| TC-VAL-05 | Branch and idempotency headers | N | M | Call a create endpoint with a malformed `X-Branch-Id` and an empty `Idempotency-Key` | 400 with a header error, nothing created | Not run |
| TC-VAL-06 | Tenant comes from the token | X | H | As tenant A, send tenant B's id in body and header on create, and read B's record id | Body/header tenant ignored; B's id returns 404 | Not run |
| TC-VAL-07 | Every endpoint cross-tenant | X | H | For each master endpoint (item, party, brand, unit, …) read, update and delete another tenant's id | 404 each time; no row changed | Not run |
| TC-VAL-08 | Option lists come from the API | F | M | Change a configured option (unit, state, schedule) in settings and reload a form | Form shows the new option; no code change needed | Not run |

## 2. Field catalogue (VALIDATION §4)

Run each field on both a party form and the API. Boundary rows give the last valid and first invalid value.

| ID | Field | Type | Pri | Valid | Invalid / boundary | Expected on invalid | Result |
|---|---|---|---|---|---|---|---|
| TC-VAL-10 | GSTIN | N/B | H | 15 chars, valid pattern and check digit, state code = party state | 14 chars; 16 chars; lowercase; wrong check digit; state code `99`; state code different from party state | `PARTY_INVALID_GSTIN` (field `gstin`); state mismatch gives its own message | Not run |
| TC-VAL-11 | PAN | N/B | H | `ABCDE1234F` | 9 chars; lowercase; `1BCDE1234F`; PAN differs from GSTIN chars 3–12 | Field error; mismatch names both fields | Not run |
| TC-VAL-12 | Drug licence number | B | H | Trimmed length 3 and 40 | length 2; length 41; blank when required for the party type; expiry date in the past | Field error; expiry past blocks "active use" | Not run |
| TC-VAL-13 | Phone (India) | B | H | 10 digits starting 6, 7, 8, 9; stored as `+91…` | starts with 5; 9 digits; 11 digits; letters | Field error; stored value is E.164 | Not run |
| TC-VAL-14 | Email | B | M | `A@Example.com` saved as lower-case | no `@`; 255 chars; spaces | Field error; stored lower-case | Not run |
| TC-VAL-15 | PIN code | N/B | M | `600001` | 5 digits; 7 digits; starts with 0; unknown PIN | Unknown PIN shows "We don't know this PIN", saving is **not** blocked (VALIDATION §4); other cases block | Not run |
| TC-VAL-16 | IFSC | N | M | `HDFC0001234` | `HDFC1001234` (5th char not 0); 10 chars | Field error (lowercase is upper-cased; an unknown code asks for bank and branch, ADR-0027) | Not run |
| TC-VAL-17 | Bank account number | B | M | 9 and 18 digits, typed twice the same | 8 digits; 19 digits; the two entries differ; letters | Field error; list shows last 4 only; DB value is encrypted (no plain digits in the column) | Not run |
| TC-VAL-18 | Udyam number | N | L | `UDYAM-TN-01-0000001` | `UDYAM-TN-1-0000001`; missing prefix; 6-digit tail | Field error | Not run |
| TC-VAL-19 | FSSAI licence number | B | L | 14 digits | 13 digits; 15 digits; letters | Field error | Not run |
| TC-VAL-20 | UPI ID | N | L | `shop.name@okbank` | no `@`; 1 char before `@`; `@b` | Field error | Not run |
| TC-VAL-21 | Percentages | B | H | `0`, `100`, `12.5`, `99.99` | `-0.01`; `100.01`; `12.345` (3 decimals) | Field error; mark-up min greater than max also rejected | Not run |
| TC-VAL-22 | HSN | B | H | 4, 6 and 8 digits that exist in `hsn_tax` for the date | 3 digits; 5 digits; 9 digits; valid shape but not in `hsn_tax` | Field error; unknown HSN has its own code | Not run |
| TC-VAL-23 | Names | B | H | 1 char; 200 chars; leading/trailing spaces | blank; 201 chars; control character (tab, `\u0000`) | Field error; saved name is trimmed | Not run |
| TC-VAL-24 | Duplicate name (item, party) | N | H | Create "Paracetamol 500" then "PARACETAMOL 500 " | Second rejected, case-insensitive and trim-insensitive | Duplicate error; existing record unchanged | Not run |
| TC-VAL-25 | Money amounts | B | H | `0`, `0.01`, `1234.50` | `-0.01`; `1.005`; `1e3`; `NaN` | Field error; no float rounding anywhere (display 2 dp, stored 4 dp) | Not run |
| TC-VAL-26 | MRP and rates | B | H | MRP `1.00`; selling rate equal to MRP; purchase rate equal to MRP | MRP `0`; selling rate MRP+0.01; purchase rate MRP+0.01 | Hard rule: selling ≤ MRP, purchase ≤ MRP | Not run |
| TC-VAL-27 | Discount % against role limit | P | H | Discount at the role's limit | Discount one step above the limit | Needs approval; without the permission it is rejected | Not run |
| TC-VAL-28 | Files | N | M | jpg, png, pdf under the size setting | `.exe` renamed to `.jpg`; file one byte over the limit; empty file | Type is sniffed from content, not the extension; clear error | Not run |
| TC-VAL-29 | Dates | B | M | Today; date inside an open financial year | Date in a locked period; date beyond future tolerance; closed year | Domain error with code | Not run |
| TC-VAL-30 | Quantity (masters: units) | B | M | Positive integer; decimal on a loose unit that allows it | `0`; negative; decimal on a unit that does not allow it | Field error | Not run |

## 3. Business rules touching masters (VALIDATION §5)

| ID | Rule | Type | Pri | Steps | Expected | Result |
|---|---|---|---|---|---|---|
| TC-VAL-40 | Tenant scoping and RLS | X | H | Run a read with the tenant context of A; then query the table directly with B's context | Only A's rows visible; B's rows absent at the database level | Not run |
| TC-VAL-41 | Deactivate, not delete, once used | F | H | Try to delete an item or party that has a document; then deactivate it | Delete refused with a clear message; deactivate works; history intact | Not run |
| TC-VAL-42 | Unique constraints in the database | N | H | Insert a duplicate code (item code, party code, number series) by SQL, bypassing the app | PostgreSQL rejects it; the unique index, not the app, stops it | Not run |
| TC-VAL-43 | Number series is gap-aware and unique | F | M | Create two documents in parallel in the same series, branch and FY | Two different numbers, no duplicate, no skipped number on failure | Not run |
| TC-VAL-44 | Idempotent create | F | H | Send the same create twice with one `Idempotency-Key` | One record; second call returns the first result | Not run |
| TC-VAL-45 | Optimistic locking | N | M | Open a record in two sessions; save in session 1, then session 2 | Session 2 gets a conflict message, no silent overwrite | Not run |
| TC-VAL-46 | Hard-coded values | F | M | Run `pnpm check:hardcode` | No GST rate, state or schedule list, role-name check or float money in code | Not run |

## 4. Audit log checks (every write is audited)

| ID | Title | Type | Pri | Steps | Expected | Result |
|---|---|---|---|---|---|---|
| TC-VAL-60 | Create is audited | F | H | Create an item, a party, a brand, a unit | One audit row each: who, when, tenant, branch, entity, after-values | Not run |
| TC-VAL-61 | Update is audited with before/after | F | H | Change an item name and a party credit limit | Audit row has the old and new values for the changed fields only | Not run |
| TC-VAL-62 | Deactivate and merge are audited | F | M | Deactivate an item; merge two items | Audit rows for each action, with the reason if one was asked | Not run |
| TC-VAL-63 | Bank detail change is audited and needs approval | F | H | Change a supplier's bank account | Approval required (fraud control); audit row; list shows masked value | Not run |
| TC-VAL-64 | Failed write leaves no audit row and no data | N | M | Submit an invalid form | 400; no record, no audit row, no half-saved child rows | Not run |
| TC-VAL-65 | Audit is tenant-scoped and permission-guarded | P/X | H | Open the audit page as a user without the permission; as tenant A look for B's rows | 403 for no permission; B's rows never shown | Not run |
| TC-VAL-66 | No secrets or patient data in audit or logs | N | H | Edit a customer's health fields and a bank account; read the audit row and the log line | No account number, no health details, no token in either | Not run |

## 5. Existing automated coverage to map

These specs and tests exist in the repo. They have **not** been checked case by case against the list above. During the run, mark the "Automated?" status per case here and add the missing ones.

- Backend (JUnit, Testcontainers): `modules/party/*IntegrationTest` (party add, lists, details, groups and opening balances, GSTIN verification, licence scan); `modules/catalog/*IntegrationTest` (item add, edit, search, merge, history, bulk update, units, schedules, seed data).
- Frontend E2E (Playwright, `apps/web/tests/e2e`): `party-add`, `suppliers`, `customers`, `doctors`, `gst-validation`, `add-medicine`, `edit-medicine`, `units`, `schedules`, `number-series`, `audit`, `admin-audit`, `permissions`, `roles`.

Gaps most likely to remain (confirm on the run): direct-API bypass of UI-only rules (TC-VAL-03), the database-level constraint cases (TC-VAL-42), cross-tenant coverage for every endpoint (TC-VAL-07), and the "no secrets in audit/log" cases (TC-VAL-66).

## 6. Defect log

| Defect # | Case | Severity (S1–S4) | Summary | Status |
|---|---|---|---|---|
| | | | | |
