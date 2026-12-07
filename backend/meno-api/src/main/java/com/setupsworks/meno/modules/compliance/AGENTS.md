# Module `compliance` — AGENTS.md

**Owner:** Kamesh · **QA:** Ashok · **Phase:** P4 · **Features:** CMP-01…07

## Purpose
Prescriptions, doctors, Schedule H/H1/X registers, licence checks, banned-drug guard.

## Owns tables
doctor (built). Planned: prescription, schedule_register_entry

## Public API (`compliance.api`)
ComplianceGuard.checkSale(lines, rx)

## Events published
—

## Allowed dependencies
Today: audit::api, tenancy::api (package-info.java). Planned as features arrive: catalog::api, files::api, party::api

## Error codes
Built: COMPLIANCE_DOCTOR_NOT_FOUND, COMPLIANCE_DOCTOR_REGISTRATION_TAKEN, COMPLIANCE_DOCTOR_REGISTRATION_INCOMPLETE, COMPLIANCE_DOCTOR_ADDRESS_INCOMPLETE, COMPLIANCE_STATE_UNKNOWN, COMPLIANCE_SEARCH_TOO_SHORT. Planned: COMPLIANCE_RX_REQUIRED, COMPLIANCE_ITEM_BANNED, COMPLIANCE_LICENCE_EXPIRED

## Module rules
1. All rules come from docs/compliance/COMPLIANCE.md confirmed items only.
2. Register entries are immutable.
3. Doctor master (`/api/v1/doctors`, `DoctorService`): builder's rules until Prakalya confirms: only the name is required; registration no. + state council together or neither (not forced for Schedule H1 yet); unique together ignoring case and spaces; an address needs line 1, PIN, state, city; phone is a 10-digit mobile; doctors are made inactive, never deleted; no commission fields (R-26).

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.
