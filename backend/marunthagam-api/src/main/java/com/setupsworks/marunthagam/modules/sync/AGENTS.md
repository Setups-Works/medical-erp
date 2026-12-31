# Module `sync` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P5 · **Features:** AUT-11 (built, partial), DSK-03 (printer profiles and counters built; printing and drawer need the desktop app), DSK-02, DSK-05, POS-15

## Purpose
Device registration and offline push/pull protocol.

## Owns tables
device, printer_profile, counter, sync_batch, sync_cursor, sync_conflict

## Built (Hub BE #1158, 05-12-2026)
`/api/v1/sync/devices`: `GET /options` (the tenant's branches), `GET` (page envelope, newest first), `POST` (register to a branch; marks onboarding step DEVICES done), `PUT /{id}` (rename, retire or bring back; `If-Match`; unchanged = no version bump, no audit). Table `device` (V202612052100), permissions `sync.device.view` / `.manage`, audit entity `DEVICE`. Rules are the builder's choices, Prakalya to confirm: name 1–60 characters, unique per branch among active devices (case-insensitive), a device is retired, never deleted, and the branch cannot change.

## Built: printer profiles and counters (Hub BE #1158, 06-12-2026, DSK-03 "printer profiles per counter")
Migration `V202612061000__sync_printer_profile_counter.sql`: tables `printer_profile` and `counter`, and `device.counter_id` (additive; the device migration is untouched). Same permissions (`sync.device.view` to read, `.manage` to change), audit entities `PRINTER_PROFILE`, `COUNTER`; a device's counter assignment is audited as a `DEVICE` update.
- `GET /api/v1/sync/devices/options` now also returns `paperSizes` (`[{code,label}]`, the platform list `paper_size` in `lookup_option`, reused: no new list) and `maxCopies` (config `meno.sync.printer-max-copies`, default 5; the database ceiling is 20).
- `/api/v1/sync/printer-profiles`: `GET ?branchId&active&page&size` (page envelope, by name), `POST`, `PUT /{id}` (`If-Match`; name, paperSize, copies, autoCut, active; branch fixed).
- `/api/v1/sync/counters`: same shape; fields name, printerProfileId (optional), hasCashDrawer, active; branch fixed.
- `PUT /api/v1/sync/devices/{id}/counter` body `{counterId}` (null = take off the counter), `If-Match`. The device response now carries `counterId` and `counterName`.
- Rules are the builder's choices, Prakalya to confirm: names 1-60 characters, trimmed, no control characters; a name is unique among a branch's ACTIVE profiles (and among its ACTIVE counters), ignoring case; copies 1 to the configured maximum; nothing is deleted (made inactive); a profile used by an ACTIVE counter can't be made inactive (409); a counter with an ACTIVE device can't be made inactive (409); a counter's profile must be an ACTIVE profile of the same branch (same-branch is also a composite foreign key), and reactivating a counter needs its profile active; a device is assigned only to an ACTIVE counter of its own branch (422 other branch, 409 inactive), a retired device can't be assigned, and RETIRING a device clears its counter link (bringing it back needs a new assignment). `auto_cut` is stored for every paper size; the form notes only thermal printers have a cutter (not enforced). Counter and profile rows are row-locked (`PESSIMISTIC_WRITE`) while a link to them is written, so the two in-use checks hold under concurrency.

**Not built:** the desktop app / installer / auto-update (DSK-01), silent printing and the cash drawer test (DSK-03 needs the desktop app: `has_cash_drawer` is only a flag), per-plan device limit (needs the plan catalogue, PLT-14), device revoke / `SYNC_DEVICE_REVOKED`, `last_sync_at` writer, push / pull, `sync.api` facade (no other module needs a device yet).

## Public API (`sync.api`)
/api/v1/sync/push, /pull (planned), /devices (built)

## POS line columns (POS-28, Hub #835)
The existing counter stores `visible_line_columns` as a stable bit mask (V202612182201), returned by `/api/v1/sync/counters` as a list of `PosLineColumn` values. A missing value from an older client defaults to all seven optional columns on create and preserves the current value on update. The API validates unique enum values; the service enforces the same rule and the database limits the mask to `0..127`. Counter reads also accept `sales.invoice.view`; writes still require `sync.device.manage`. This config only controls which line fields render; item search, batch selection, and invoice posting are not built.

## Events published
OfflineInvoiceAccepted, SyncConflictRaised

## Allowed dependencies
sales::api, returns::api, payment::api, catalog::api, party::api, inventory::api, pricing::api, tenancy::api (today the code uses audit::api and tenancy::api only)

## Error codes
SYNC_DEVICE_BRANCH_INVALID (400), SYNC_DEVICE_NAME_TAKEN (409), SYNC_DEVICE_NOT_FOUND (404), SYNC_DEVICE_RETIRED (409), SYNC_PRINTER_PROFILE_NAME_TAKEN (409), SYNC_PRINTER_PROFILE_NOT_FOUND (404), SYNC_PRINTER_PROFILE_IN_USE (409), SYNC_PRINTER_PAPER_SIZE_INVALID (400), SYNC_PRINTER_COPIES_INVALID (400), SYNC_PRINTER_PROFILE_INVALID (400, counter form), SYNC_COUNTER_NAME_TAKEN (409), SYNC_COUNTER_NOT_FOUND (404), SYNC_COUNTER_IN_USE (409), SYNC_COUNTER_INVALID (400), SYNC_COUNTER_INACTIVE (409), SYNC_COUNTER_BRANCH_MISMATCH (422), SYNC_COUNTER_PRINTER_INACTIVE (409), SYNC_COUNTER_COLUMNS_INVALID (400); planned: SYNC_DEVICE_REVOKED, SYNC_SCHEMA_TOO_OLD

## Module rules
1. Read docs/architecture/OFFLINE_SYNC.md fully first.
2. Idempotent by document UUID; accept-and-flag conflict policy; never overwrite silently.

Also follow `backend/marunthagam-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.

## Built: device not synced alert (NTF-05, 18-12-2026)
`DeviceNotSyncedAlertSource` (DEVICE_NOT_SYNCED) over `DeviceAlertStore`: ACTIVE devices with `coalesce(last_sync_at, created_at)` older than the rule's hours; weekly repeat; recipients `sync.device.manage`. Module now depends on `notification::api`. Rules: R-62.

## Device management (PLT-11, DSK-05, `/admin/devices`, Hub BE #1476 / FE #1477)
- `GET /api/v1/sync/devices/{id}/status` (any signed-in person of the tenant): `active` false once a device is retired; the desktop app then erases its local data. Registering, renaming and retiring stay on the endpoints above.
- `GET /api/v1/auth/sessions`, `DELETE /api/v1/auth/sessions/{id}`: a person's own sign-in sessions (one per refresh-token family); another person's is 404 `AUTH_SESSION_NOT_FOUND`.
- SEC-02: `PUT /api/v1/sync/devices/{id}/key` stores a computer's Ed25519 public key. `sync::api.OfflineBills` checks signatures and keeps the `offline_bill` register; `sales` posts through `POST /api/v1/pos/offline-bills` (retry / dismiss for quarantined ones). Format: `contracts/sync/offline-bill-signature.md`. A quarantined bill notifies everyone with `sync.device.manage`.
- DSK-02: the counter's read-only copy is `GET /api/v1/pos/offline-catalogue` and `POST …/changes` (in `sales`); it uses `OfflineBills.syncedBranch` for the device's branch. Not built: `/sync/push` and `/sync/pull`, `sync_conflict`. Another kind of offline document implements `sync::api.OfflineDocumentPoster` (`offline_bill.kind`, ADR-0034).

## Tenant health probe (PLT-40, Hub BE #1504)
- `DeviceSyncHealthProbe` answers the DEVICE_SYNC check of the tenant health page (`platform::api` `TenantHealthProbe`, see the platform AGENTS.md): ACTIVE devices silent past the warn hours via `DeviceAlertStore`. `sync` now also depends on `platform::api`.
