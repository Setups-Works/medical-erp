# Module `imports` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P3 · **Features:** PLT-16 (data import), ADM-06 (import centre) · Hub BE #1080

## Purpose
Every bulk import is a **job**: upload a file, check it without writing anything (dry run), review the counts and error rows, approve, and the valid
rows are created. The module is generic: it knows nothing about medicines, suppliers or customers. The module that owns the data adds one
`ImportHandler` bean for its type; the Import centre does the rest.

## Owns tables
`import_job`, `import_row` (V202612021301). The file itself is `files.stored_file`.

## Public API (`imports.api`) — what a module implements to offer an import type
`ImportHandler`: `type()` (lower snake case, used in URLs), `label()`, `permission()` (needed to upload and approve this type), `columns()` (`ImportColumn`
key, label, required, help, example), `duplicateKeys(row)` (values that must not repeat inside one file), `validate(row)` → `List<RowError>` (all problems at once,
no writes, called in the dry run and again at commit) and `create(row)` → new record id (in the commit transaction, throws `ImportRowRejected` when it can't
be created after all). Rules for a handler: the same checks and messages as the manual screen; unknown master values (a manufacturer, a unit) are errors,
never silently created; create through the owning module's normal create path so its audit entries apply; neither method checks permissions (the Import
centre did, the worker thread has no sign-in) and the tenant is `TenantContext`.
Implemented today: `items` in `catalog.service.ItemImportHandler`, `suppliers` in `party.service.SupplierImportHandler` (permission `party.supplier.create`), `customers` in `party.service.CustomerImportHandler` (permission `party.customer.create`). **New types (customers, suppliers…) = a handler in the owning module + its tests; no
change here.** `catalog` depends on `imports::api`, never the other way round (no cycle).

## Job flow and states
```
upload (POST, 202) → UPLOADED → VALIDATING → VALIDATED ──approve──→ COMMITTING → COMPLETED
                         │           │            │  └─discard→ DISCARDED            (valid rows created, error rows skipped)
                         └───────────┴────────────┴─────────→ FAILED (also from COMMITTING; rerun or discard it)
```
- **Upload** (request thread, one transaction): permission `imports.job.manage` + the type's permission; the file is stored and sniffed (`files::api`),
  the header is matched to the columns and the rows are counted. Anything that can never work is a **400 and nothing is kept** (wrong type, too large,
  too many rows, missing / duplicated column, header only). Then the job is created UPLOADED and checked after commit.
- **Dry run** (`ImportWorker.validate`, bounded worker pool, `TenantContext.callAs(tenant, user)` so RLS and audit see the right tenant): every row goes through
  `validate` and the in-file duplicate check; rows and counts are written, the masters are not. UPLOADED → VALIDATING (own short transaction, so the screen
  shows "checking") → VALIDATED.
- **Approve** (`POST /{id}/approve`, `If-Match` = version): needs VALIDATED and at least one valid row; sets COMMITTING and dispatches the commit.
  Idempotent: approving a COMMITTING job returns it (202), a COMPLETED job returns the same result (200); nothing is created twice. Any other state is 409
  IMPORTS_STATE_CONFLICT; a stale version is 409 COMMON_VERSION_CONFLICT; a missing If-Match is 428.
- **Commit** (`ImportWorker.commit`): the valid rows are checked **again** (a record added since the dry run) and created in **one transaction**, each in a
  JDBC savepoint: a row that became a duplicate turns into an ERROR row, the others carry on; any unexpected failure rolls everything back and the job
  is FAILED (nothing created). Partial commit by design: error rows are skipped, the person fixes them from the error file and uploads again.
- **Re-run** (`POST /{id}/rerun`): a new job from the same stored file (`rerunOf` set), validated again; for after the missing masters were added.
  Allowed from VALIDATED, COMPLETED, FAILED, DISCARDED. **Discard** (`POST /{id}/discard`, If-Match): UPLOADED, VALIDATED, FAILED only (never after COMPLETED, not
  while a worker is on it); discarding a DISCARDED job returns it.
- **Sweeper** (`ImportSweeper`, at start-up and every `meno.imports.sweep-interval`): a job still UPLOADED / VALIDATING / COMMITTING after `meno.imports.stale-after`
  (30 min; the server restarted mid-way) becomes FAILED with "nothing from this attempt was imported". Safe because a dead commit transaction created nothing.

## Endpoints (`/api/v1/imports`, RFC 9457 errors, page envelope `{items,page,size,totalItems,totalPages}`)
`GET /types` · `GET /types/{type}/template` (text/csv) · `POST` multipart `type` + `file` (202) · `GET ?type&status&page&size` (newest first) · `GET /{id}` (ETag = version) ·
`GET /{id}/rows?status&page&size` · `GET /{id}/errors` (text/csv: your columns + `error`, UTF-8 with byte order mark) · `POST /{id}/approve` · `POST /{id}/rerun` · `POST /{id}/discard`.
Jobs of another tenant are 404 IMPORTS_JOB_NOT_FOUND on every endpoint. The error CSV (and the template) never write a formula: a cell starting with `= + - @`
(or tab / CR) gets a leading single quote (`domain/ErrorCsv`).

## Permissions (ADR-0014)
`imports.job.view` (types, template, list, job, rows, error file) and `imports.job.manage` (upload, approve, rerun, discard) for OWNER, ADMIN, INVENTORY_MANAGER
(PAGES.md: OW IM; ⚠ ADMIN included as the first release's temporary admin role; Prakalya to confirm). **Plus** the handler's permission to upload, approve, rerun or
discard that type (`items` → `catalog.item.manage`, so ADMIN sees jobs but can't import medicines). `GET /types` says per type whether the signed-in person may use it (`allowed`).

## Audit
Entity IMPORT_JOB: CREATE (uploaded / re-ran), UPDATE (checked, imported, failed), APPROVE, DISCARD, each with the counts. The medicines a job creates are normal CREATE ITEM entries.
Entity FILE (from `files`).

## Configuration (`meno.imports.*`, rule 13) — ⚠ values are builder's choices, Prakalya to confirm
`max-file-bytes` 5 MB · `max-rows` 5,000 data rows · `workers` 2 · `queue-capacity` 20 (beyond that upload answers 503 IMPORTS_BUSY) · `stale-after` PT30M · `sweep-interval` PT10M.

## File rules (all types)
Header row required (the first non-empty row); header names are matched to the handler's columns ignoring case, spaces and punctuation, by key or label; unknown columns are ignored
with a job warning; a missing required column is 400 IMPORTS_COLUMNS_MISSING; a column twice is 400 IMPORTS_COLUMN_DUPLICATED; empty rows are skipped (a warning counts them); row
numbers are the file's lines as Excel shows them (header = 1). Only the first sheet of an xlsx is read. CSV is comma separated UTF-8. Cells are text (a number cell is read as
its text, `10` not `10.0`).

## Error codes
IMPORTS_JOB_NOT_FOUND (404, also another tenant's job) · IMPORTS_TYPE_UNKNOWN (404 on template / 400 on upload) · IMPORTS_COLUMNS_MISSING, IMPORTS_COLUMN_DUPLICATED,
IMPORTS_TOO_MANY_ROWS, IMPORTS_FILE_EMPTY, IMPORTS_FILE_UNREADABLE (400) · IMPORTS_STATE_CONFLICT, IMPORTS_NO_VALID_ROWS, COMMON_VERSION_CONFLICT (409) · IMPORTS_BUSY (503) ·
from `files`: FILES_TOO_LARGE, FILES_TYPE_NOT_ALLOWED (400). Row-level codes (in `rows`, not HTTP errors): IMPORTS_DUPLICATE_IN_FILE, IMPORTS_DUPLICATE_EXISTS, plus the handler's
(`items`: NOT_BLANK / SIZE / PATTERN like the form, CATALOG_SCHEDULE_UNKNOWN, CATALOG_PACK_QUANTITY_INVALID, CATALOG_RX_REQUIRED_INVALID, CATALOG_MANUFACTURER_UNKNOWN,
CATALOG_MANUFACTURER_INACTIVE, CATALOG_ITEM_CODE_TAKEN, CATALOG_ITEM_DUPLICATE).

## Module rules
1. Validation never writes to a master; only the commit does, in one transaction.
2. The tenant of a worker thread is set explicitly from the job's request; never from a request body.
3. Keep row values and personal data out of logs and `import_job.message`.
4. Not built: purchase handlers (they add handlers; customers, suppliers, opening stock and opening balances are built), Excel templates with dropdowns (PLT-32), migration importers (PLT-26), update-existing mode, a
   download of the original file, per-type limits, object storage for files, notifying the person when a job finishes.

## Dependencies
Allowed: `files::api`, `audit::api`. New dependency: Apache Commons CSV 1.14.1 (reading and writing CSV) and fastexcel-reader 0.20.3 (read-only xlsx streaming; no Apache POI).

Also follow `backend/marunthagam-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.

## Create missing masters (CAT-29, Hub #1302 / #1303, 16-12-2026, V202612161100)
- Opt-in per job: `createMissing` on the upload (kept on a re-run), ignored for a type whose handler says `canCreateMasters()` false. A handler may return `newMasters(row)` for a valid row; the dry run stores them once per kind and name with the number of rows (`import_job.new_masters`), and the job view returns `createMissing` and `newMasters`. Nothing is created until approval, which creates them in the commit transaction, audited.
- Only `items` supports it, for **manufacturers** (an unknown one is then not an error; a deactivated one still is). Brand is free text on a medicine, and category and unit are not import columns, so there is nothing to create for them here (the Add medicine page already adds a category, unit, class or storage condition from the form).
- The AI bill-photo onboarding page (`/masters/items/ai-onboard`, MKT-09) does not use this module: the bill is read in the browser and each medicine is added through `POST /items` (see `assistant` AGENTS.md).
## Onboarding data step and two more import types (Hub #1286 / #1287, PLT-16, AUT-10, INV-11, PTY-10, 13-12-2026)
- `opening_stock` in `inventory.service.OpeningStockImportHandler` (permission `inventory.opening.manage`, OWNER and INVENTORY_MANAGER; V202612131600): a row = a batch + its `stock_balance` + one `OPENING` movement (`source_type OPENING_IMPORT`), through `StockLedger.opening`, audited as BATCH CREATE. Columns: medicine code, branch code (empty = the only branch), batch number, expiry (`MM/YYYY` or `YYYY-MM-DD`, last day of the month), MRP, purchase rate (optional), quantity in packs (up to 4 decimals). Stock is written in base units: packs x the pack-to-loose conversion (1 without a loose unit), with `landed_cost` = pack rate / units per pack; a medicine with a loose unit and no conversion is `INVENTORY_OPENING_UNIT_CONVERSION_MISSING`. Errors: `INVENTORY_OPENING_{ITEM_REQUIRED,ITEM_UNKNOWN,BRANCH_REQUIRED,BRANCH_UNKNOWN,BATCH_INVALID,EXPIRY_INVALID,EXPIRED,MRP_INVALID,RATE_INVALID,QTY_INVALID,BATCH_EXISTS}`. Builder's choices, Prakalya to confirm: an expired batch is an error, a batch that already exists is an error (an import never adds to stock), the medicine must be active.
- `opening_balances` in `party.service.OpeningBalanceImportHandler` (permission `party.opening.manage`): sets a supplier's, customer's or retailer's opening balance (amount above 0, Dr or Cr) found by code, else exact name within the type. Errors `PARTY_OPENING_{PARTY_REQUIRED,PARTY_UNKNOWN,AMOUNT_INVALID,SIDE_REQUIRED,EXISTS}` (a party that already has one is an error: never overwritten; a name matching two parties is "unknown").
- `inventory` now depends on `imports::api`.
- Still not built: outstanding bills and ledger opening balances (no ledger or bills tables yet), the Dr = Cr check, and importers for Marg / Tally / Busy / Vyapar / GoFrugal exports (PLT-26): their export layouts are not in `docs/compliance/RESEARCHED_ANSWERS.md` and need a researched, signed-off column mapping first.

## Files from other software (PLT-26, Hub #1286 / #1287, V202612181500)
- `GET /api/v1/imports/sources` (`imports.job.view`) → `{enabled, items:[{code,label}]}`; empty while the business setting `imports.sources_enabled` is off (default). `POST /api/v1/imports` takes an optional `source`: 400 `IMPORTS_SOURCE_OFF` when the setting is off, `IMPORTS_SOURCE_UNKNOWN` for a code not in `import_source`. The job keeps `source` (kept on a re-run); the worker reads the header again with the same aliases.
- `ColumnMapping.of(columns, header, aliases)`: a column's own key or label always wins over an alias; an alias for a column the handler lacks is ignored; unmatched headers are still warnings. Aliases are rows in `import_source_alias` (never code); the module now depends on `tenancy::api` (`SettingsFacade`).
- The alias names are unconfirmed (R-58, confidence C): none of the five publishes its export headings. Not built: native Marg / Tally files, ledger openings and outstanding bills, a field mapper for unknown headings.

## Outstanding bills (PLT-16, AUT-10, Hub #1286 / #1287, V202612181600)
- `opening_bills` in `party.service.OpeningBillImportHandler` (permission `party.opening.manage`), table `party_opening_bill` through `party.repository.OpeningBillRepository`. Columns: Type, Code or Name, Bill number, Bill date (`YYYY-MM-DD` or `DD/MM/YYYY`, not in the future), Due date (optional, not before the bill date, empty = bill date), Amount (above 0, 2 decimals). Side follows the party type (supplier CR, customer / retailer DR). Each committed row inserts the bill and raises `party.opening_balance` by it in one statement, so the balance is always the sum of the bills and the ledgers are unchanged.
- Errors: `PARTY_OPENING_{PARTY_REQUIRED,PARTY_UNKNOWN,AMOUNT_INVALID,BILL_NO_INVALID,BILL_DATE_INVALID,BILL_DATE_FUTURE,DUE_DATE_INVALID,DUE_BEFORE_BILL,BILL_EXISTS,EXISTS_NO_BILLS}`. A party with a hand-typed or `opening_balances`-imported balance is `EXISTS_NO_BILLS` (bills never stack on a total); a party with bills is `PARTY_OPENING_EXISTS` for the `opening_balances` import. Builder's choices, Prakalya to confirm.
- **Off by default (R-59):** the handler's `requiredSetting()` is `imports.opening_ledger_enabled`; while it is off the type is missing from `GET /types` and its template, upload and re-run answer 400 `IMPORTS_TYPE_OFF`. `ImportHandler.requiredSetting()` is the general switch for any unconfirmed type.
- Source aliases for the five programs are seeded for this type too (confidence C, R-58, behind `imports.sources_enabled`).
- Ageing: `GET /suppliers/{id}/outstanding` and `/customers/{id}/outstanding` (reporting) read `party.api.OpeningBills` and age each imported bill by its own due date as a normal bill (doc type of an invoice, branch name "Opening bill"); the party's opening balance is then not counted again (it is their total). A branch filter leaves them out, like the opening balance. The ledger statements still start from the single opening balance (same total).
- Not built: editing or deleting an imported bill.

## Ledger opening balances and the Dr = Cr check (PLT-26, AUT-10, V202612181700)
- `ledger_openings` in `accounting.service.LedgerOpeningImportHandler` (permission `accounting.opening.manage`: OWNER, ACCOUNTANT): each row creates a `ledger_account` (code, name, group from the `ledger_kind` option list, amount above 0, Dr or Cr), audited as LEDGER_ACCOUNT CREATE. Code and name unique per business; an import never changes an existing account. Errors `ACCOUNTING_LEDGER_{CODE_INVALID,CODE_TAKEN,NAME_INVALID,NAME_TAKEN,KIND_UNKNOWN,AMOUNT_INVALID,SIDE_REQUIRED}`.
- `GET /api/v1/accounting/opening-balance-check` (`accounting.opening.view`: OWNER, ACCOUNTANT, AUDITOR) adds the party openings (`party.api.OpeningBalances`) to the ledger accounts and returns `ledgerAccounts`, `parties`, `total` (debit, credit), `difference`, `differenceSide` DR | CR | NIL, `balanced`, `anyRecorded`. The difference is shown, never forced. Stock value is not counted: it is a ledger line like any other. The data step shows it once something is recorded.
- `accounting` now depends on `audit::api` and `imports::api`. The chart of accounts proper, vouchers and books (ACC-03..10) are still not built.

## Tenant health probe (PLT-40, Hub BE #1504)
- `FailedJobsHealthProbe` / `ImportHealthStore` answer the FAILED_JOBS check of the tenant health page (`platform::api` `TenantHealthProbe`): FAILED jobs in the last days with no COMPLETED re-run. `imports` now also depends on `platform::api`.
