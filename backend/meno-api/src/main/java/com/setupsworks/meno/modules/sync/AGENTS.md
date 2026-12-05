# Module `sync` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P5 · **Features:** AUT-11 (built, partial), DSK-02, DSK-05, POS-15

## Purpose
Device registration and offline push/pull protocol.

## Owns tables
device, sync_batch, sync_cursor, sync_conflict

## Built (Hub BE #1158, 05-12-2026)
`/api/v1/sync/devices`: `GET /options` (the tenant's branches), `GET` (page envelope, newest first), `POST` (register to a branch; marks onboarding step DEVICES done), `PUT /{id}` (rename, retire or bring back; `If-Match`; unchanged = no version bump, no audit). Table `device` (V202612052100), permissions `sync.device.view` / `.manage`, audit entity `DEVICE`. Rules are the builder's choices, Prakalya to confirm: name 1–60 characters, unique per branch among active devices (case-insensitive), a device is retired, never deleted, and the branch cannot change.

**Not built:** per-plan device limit (needs the plan catalogue, PLT-14), counters, printer profiles, device revoke / `SYNC_DEVICE_REVOKED`, `last_sync_at` writer, push / pull, `sync.api` facade (no other module needs a device yet).

## Public API (`sync.api`)
/api/v1/sync/push, /pull (planned), /devices (built)

## Events published
OfflineInvoiceAccepted, SyncConflictRaised

## Allowed dependencies
sales::api, returns::api, payment::api, catalog::api, party::api, inventory::api, pricing::api, tenancy::api (today the code uses audit::api and tenancy::api only)

## Error codes
SYNC_DEVICE_BRANCH_INVALID (400), SYNC_DEVICE_NAME_TAKEN (409), SYNC_DEVICE_NOT_FOUND (404); planned: SYNC_DEVICE_REVOKED, SYNC_SCHEMA_TOO_OLD

## Module rules
1. Read docs/architecture/OFFLINE_SYNC.md fully first.
2. Idempotent by document UUID; accept-and-flag conflict policy; never overwrite silently.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
