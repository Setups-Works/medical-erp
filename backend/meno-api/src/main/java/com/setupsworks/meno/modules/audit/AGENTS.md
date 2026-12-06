# Module `audit` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P1 (trail) / P2 (report) · **Features:** PLT-12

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

`from` inclusive, `to` exclusive (ISO-8601 instants; the client turns the user's local days into instants).

Activity timeline (`/activity`, DSH-07): `ActivityTimelineService` reads the same trail as one-line summaries (no before / after / ip) and groups kinds of record into areas with `ActivityModule` (a presentation grouping the builder chose, Prakalya to confirm; `OTHER` = anything unlisted). `audit.activity.view` (V202612061500): OWNER and BRANCH_MANAGER; Auditor gets it when that role exists. No branch filter: `audit_log` has no branch column, so a branch manager sees the whole business.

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
- Archiving old months (detach + export) is not built; retention comes with ADM-18.
- Failed sign-ins aren't recorded: identity doesn't reveal which account an unknown identifier belongs to.
- Export (Excel / PDF) and streaming to a SIEM come with ADM-18.

- PLT-12: `module` filter on `/api/v1/audit-events` (areas derived from the record type; OTHER = every type not mapped), `modules` in `/options`, `module` / `moduleLabel` on each entry. Also served at `/admin/audit`.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4.
