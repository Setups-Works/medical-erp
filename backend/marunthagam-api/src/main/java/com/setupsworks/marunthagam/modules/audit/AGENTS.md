# Module `audit` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P1 (trail) / P2 (report) · **Features:** PLT-12, ADM-18, SEC-01 (audit log part)

## Purpose
Append-only audit trail for masters, documents, set-up and sign-ins, and the Audit report that reads it
(`/reports/audit`).

## Owns tables
`audit_log` (V202611291200): partitioned by month on `at` (`audit_log_YYYY_MM` for 2026-11 … 2027-12 plus
`audit_log_default`; `audit_log_add_month(date)` adds a month), RLS `tenant_isolation`, insert-only trigger
(`trg_audit_log_insert_only` refuses update and delete).

## Partition upkeep
`AuditPartitionJob` runs at start-up and daily (`meno.audit.partitions.cron`, UTC) and creates the missing months from
this month to `meno.audit.partitions.months-ahead` (default 12, max 36) ahead through `audit_log_ensure_months(n)`
(V202611301800). The app's role has no DDL rights, so that function is `SECURITY DEFINER` (runs as the Flyway owner)
and can only add those partitions. Each new month starts where the previous partition ends, so bounds never depend on
a session time zone. It takes an advisory lock (safe on several instances) and skips existing months. A month whose
rows already sit in `audit_log_default` is not created: the job logs an error, and someone moves those rows out first.
A failed run is logged, never fatal: entries still land in the default partition.

## Tamper-evident chain (SEC-01, V202612111500)
Every `audit_log` row gets `seq` (1, 2, 3 … per tenant, no gaps), `prev_hash` and `hash` from the trigger
`trg_audit_log_chain` (BEFORE INSERT; values sent by the app are overwritten). `hash = SHA-256(jsonb_build_array(
'meno-audit-v1', prev_hash hex, seq, id, tenant, user, action, entity_type, entity_id, summary, before, after, ip,
at in microseconds))`: the one definition is the SQL function `audit_row_hash`, used by the trigger and the verifier, so
Java has no copy of the format. The trigger takes a per-tenant advisory lock until commit and updates
`audit_chain_head` in the same transaction (a rollback leaves no gap); audit writes of one tenant therefore queue
briefly, which is the price of a linear chain. Rows from before the migration have no `seq` and stay outside the chain.
- `AuditChainService.check(tenant)` (also behind `POST /audit-events/integrity/verify`, read-only): finds the first
  entry whose number is not the next one (GAP), whose previous hash is not the one before's hash (LINK) or whose hash is not
  what its fields give now (CONTENT); then compares the head, the row count, and every signed anchor.
- `AuditAnchorJob` (daily 00:10 UTC, `meno.audit.chain.cron` / `.enabled`): signs the head of each tenant once a day into
  `audit_anchor` (insert-only; HMAC-SHA256 with a key derived from `meno.audit.keyring` / `meno.audit.key-id`, the key
  id is stored), then verifies and keeps the answer in `audit_chain_check` for the page. A break logs
  `AUDIT_CHAIN_BREAK` at ERROR (the S1 alert rule keys on it). No key set = no anchors, the chain is still verified.
- **Not built (needs infrastructure, DevOps):** the copy of each anchor in immutable object storage (ADR-0016), the S1 alert rule
  itself, and chains for posted documents and statutory registers (their modules add them with `audit_row_hash`'s
  pattern). ADR-0016 is still Proposed.

## Export and streaming (ADM-18)
- `GET /audit-events/export?format=CSV|JSON&userId&action&entityType&entityId&from&to` (`audit.log.export`): oldest first,
  chain number + hash per entry, at most `meno.audit.export.max-rows` (50 000, builder's choice, Prakalya to confirm; headers
  `X-Meno-Export-Truncated` / `-Total`), CSV with a BOM and a leading `'` on cells that start `= + - @` (formula
  injection). The download is itself an audit entry (`EXPORT` on `AUDIT_LOG`). No area filter.
- `/api/v1/audit-stream-endpoints` (`audit.stream.manage`): a business adds https addresses; `AuditStreamDelivery`
  (poll `meno.audit.stream.poll-ms`) posts new entries in chain order, at least once, in batches of `.batch-size`:
  body `{type:"audit.entries", streamId, sentAt, events:[{number,…,hash}]}`, header
  `X-Meno-Signature: t=<unix>,v1=<hex HMAC-SHA256 of "t.body">`. The secret is derived (not stored) from the audit key,
  endpoint id and `secret_version`, shown once on create / rotate. A new stream starts at the chain's end. Backoff 30 s
  doubling to 1 h; off after 25 failures in a row. Addresses: https only and public (no loopback, private, link-local,
  CGNAT, unique-local), checked when saved and before every delivery, redirects never followed (`common.web.PublicUrlGuard`);
  `meno.audit.stream.allow-insecure` lifts that for local development and tests only.
- Errors: `AUDIT_STREAM_URL_INVALID` (400), `AUDIT_STREAM_LABEL_TAKEN` (409), `AUDIT_STREAM_NOT_FOUND` (404),
  `AUDIT_STREAM_NOT_CONFIGURED` (503, no key).

## Public API (`audit.api`)
- `AuditRecorder.record(AuditEvent)` — call inside the business transaction. `AuditEvent.of(action, entity, id,
  summary).before(x).after(y)`; `x` / `y` are maps or records. Tenant and person come from the request;
  `.by(tenantId, userId)` only where there is no tenant yet (sign-in, password reset by link).
- `AuditAction`, `AuditEntity` — the vocabulary (stored by name, shown by label). Add values, never rename.
- `AuditHistory.recent(entity, id, limit)` — newest entries of one record for a page that shows history (Medicine
  details). It does no permission check: the calling module checks its own permission first.
- `AuditPeople` — names of a tenant's people; implemented by identity (`AuditPeopleDirectory`) so audit never
  depends on identity.

## Endpoints
| Method | Path | Permission |
|---|---|---|
| GET | `/api/v1/activity/options` | `audit.activity.view` |
| GET | `/api/v1/activity?userId&module&from&to&page&size` | `audit.activity.view` |
| GET | `/api/v1/audit-events/options` | `audit.log.view` |
| GET | `/api/v1/audit-events?userId&action&entityType&entityId&from&to&page&size` | `audit.log.view` |
| GET | `/api/v1/audit-events/export?format&…filters` | `audit.log.export` |
| GET | `/api/v1/audit-events/integrity` | `audit.log.view` |
| POST | `/api/v1/audit-events/integrity/verify` | `audit.log.view` |
| GET POST | `/api/v1/audit-stream-endpoints` | `audit.stream.manage` |
| PUT DELETE | `/api/v1/audit-stream-endpoints/{id}` | `audit.stream.manage` |
| POST | `/api/v1/audit-stream-endpoints/{id}/rotate-secret` | `audit.stream.manage` |

`from` inclusive, `to` exclusive (ISO-8601 instants; the client turns the user's local days into instants).

Activity timeline (`/activity`, DSH-07): `ActivityTimelineService` reads the same trail as one-line summaries (no before / after / ip) and groups kinds of record into areas with `ActivityModule` (a presentation grouping the builder chose, Prakalya to confirm; `OTHER` = anything unlisted). `audit.activity.view` (V202612061500): OWNER and BRANCH_MANAGER; Auditor gets it when that role exists. A branch manager sees the whole business and may narrow it to a branch.

**Branch of an entry (V202612314100):** `audit_log.branch_id` is filled by `AuditRecorderService` through `AuditBranchStore`: the branch of the record named (its table in `TABLES`), else a `branchId` in the before / after values. A new branch-owned kind of record needs a line in `TABLES`. Older entries and business-wide work have none. It is a filter label and **not** part of the hash chain.

## Who records today
auth (sign-in, sign out everywhere), identity (user access / deactivate / reactivate, roles, permission grants,
invitations, invitation accepted, password reset), tenancy (business profile, company, licences, branches, books,
settings, skipped steps, go-live), catalog (medicine changes, manufacturers added from the medicine form). New modules record their own writes (root rule 10).

## Events published
—

## Allowed dependencies
— (other modules depend on `audit::api`)

## Error codes
`AUDIT_RANGE_INVALID` (400): the period's start is not before its end.

## Module rules
1. Insert-only; no update/delete endpoints. The database trigger enforces it too.
2. Store before/after JSON with secrets and PII masked (`AuditMasker`): keys containing password / secret / token /
   hash / otp / api key are hidden; email keeps the first letter and domain; mobile / phone / PAN / Aadhaar / account
   numbers keep the last 4. Keep contact details out of `summary`.
3. Read with `audit.log.view` only (OWNER today; the Auditor role gets it when it is seeded).

## Open points
- RLS is set on `audit_log` only. Partitions read directly (`audit_log_2026_11`, `audit_log_default`) don't carry the
  policy, and `meno_app` can select them through default privileges. The app always reads through `audit_log`;
  revoke direct partition access when roles are hardened (SECURITY.md least privilege).
- Archiving old months (detach + export) is not built; retention is a later task (export exists now).
- Failed sign-ins aren't recorded: identity doesn't reveal which account an unknown identifier belongs to.
- Export is CSV / JSON (no Excel / PDF).

- PLT-12: `module` filter on `/api/v1/audit-events` (areas derived from the record type; OTHER = every type not mapped), `modules` in `/options`, `module` / `moduleLabel` on each entry. Also served at `/admin/audit`.

Also follow `backend/marunthagam-api/AGENTS.md` (module template) and root `AGENTS.md` §4.
