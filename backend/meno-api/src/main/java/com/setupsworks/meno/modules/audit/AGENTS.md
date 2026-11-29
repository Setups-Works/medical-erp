# Module `audit` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P1 (trail) / P2 (report) · **Features:** PLT-12

## Purpose
Append-only audit trail for masters, documents, set-up and sign-ins, and the Audit report that reads it
(`/reports/audit`).

## Owns tables
`audit_log` (V202611291200): partitioned by month on `at` (`audit_log_YYYY_MM` for 2026-11 … 2027-12 plus
`audit_log_default`; `audit_log_add_month(date)` adds a month), RLS `tenant_isolation`, insert-only trigger
(`trg_audit_log_insert_only` refuses update and delete).

## Public API (`audit.api`)
- `AuditRecorder.record(AuditEvent)` — call inside the business transaction. `AuditEvent.of(action, entity, id,
  summary).before(x).after(y)`; `x` / `y` are maps or records. Tenant and person come from the request;
  `.by(tenantId, userId)` only where there is no tenant yet (sign-in, password reset by link).
- `AuditAction`, `AuditEntity` — the vocabulary (stored by name, shown by label). Add values, never rename.
- `AuditPeople` — names of a tenant's people; implemented by identity (`AuditPeopleDirectory`) so audit never
  depends on identity.

## Endpoints
| Method | Path | Permission |
|---|---|---|
| GET | `/api/v1/audit-events/options` | `audit.log.view` |
| GET | `/api/v1/audit-events?userId&action&entityType&entityId&from&to&page&size` | `audit.log.view` |

`from` inclusive, `to` exclusive (ISO-8601 instants; the client turns the user's local days into instants).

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
- A monthly job that calls `audit_log_add_month` ahead of time (rows land in `audit_log_default` until then; a
  month with rows in the default partition can't be added without moving them).
- Failed sign-ins aren't recorded: identity doesn't reveal which account an unknown identifier belongs to.
- Export (Excel / PDF) and streaming to a SIEM come with ADM-18.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4.
