# Module `compliance` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P4 · **Features:** CMP-01…07

## Purpose
Prescriptions, doctors, Schedule H/H1/X registers, licence checks, banned-drug guard.

## Owns tables
`prescription`, `prescription_attachment`, `prescription_access_event`, `tenant_prescription_vault_policy`, `schedule_register_entry`

## Public API (`compliance.api`)
ComplianceGuard.checkSale(lines, rx)

## Events published
—

## Allowed dependencies
audit::api, catalog::api, identity::api, tenancy::api

## Error codes
COMPLIANCE_RX_REQUIRED, COMPLIANCE_ITEM_BANNED, COMPLIANCE_LICENCE_EXPIRED, COMPLIANCE_PRESCRIPTION_NOT_FOUND, COMPLIANCE_SCHEDULE_NOT_FOUND, COMPLIANCE_BRANCH_UNAVAILABLE, COMPLIANCE_DATE_RANGE_INVALID, COMPLIANCE_ACCESS_PURPOSE_INVALID, COMPLIANCE_ATTACHMENT_SIZE_INVALID, COMPLIANCE_ATTACHMENT_TYPE_INVALID, COMPLIANCE_ATTACHMENT_UNREADABLE, COMPLIANCE_ATTACHMENT_INTEGRITY_FAILED, COMPLIANCE_VAULT_NOT_CONFIGURED, COMPLIANCE_VAULT_KEY_UNAVAILABLE, COMPLIANCE_VAULT_DECRYPT_FAILED

## Module rules
1. All rules come from docs/compliance/COMPLIANCE.md confirmed items only.
2. Register entries are immutable.
3. Prescription payloads and attachments are AES-GCM encrypted before persistence; KEKs come from Key Vault/app settings and never source control.
4. Reads of prescription metadata, details, and attachment bytes require a closed access-purpose code and append an immutable access event. Never include patient fields or original filenames in audit summaries/logs.
5. Retention years are read from the tenant's `schedule_rule`; null means not configured. The placeholder example is not applied to tenant data. No automatic deletion runs until R-09 confirms the start trigger and exceptions (TODO: SEC-17 / R-09).
6. Invoice IDs are snapshots until the sales module publishes a facade and invoice table; cross-reference existence is not yet verified.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
