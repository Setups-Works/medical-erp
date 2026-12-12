# Module `subscription` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P6 · **Features:** PLT-14

## Purpose
Plans, edition limits, usage counters, trials.

## Owns tables
plan, tenant_subscription, usage_counter

## Public API (`subscription.api`)
SubscriptionFacade.limits()

## Events published
PlanChanged

## Allowed dependencies
tenancy::api

## Error codes
SUBSCRIPTION_LIMIT_REACHED

## Module rules
1. Limits are soft-warned at 90 % and enforced at 100 % except for billing (never stop a counter mid-day).

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.

## Built: plan catalogue (LIC-01, Hub #1282/#1283, 11-12-2026)
- `GET|POST /api/v1/platform/plans`, `PUT /{id}` (If-Match), permission `platform.plan.manage` (MENO staff). Table `plan` (V202612111100), platform realm only by RLS. Changes go to `platform_change` through `platform::api` `PlatformChangeLog`.
- Error codes: `SUBSCRIPTION_PLAN_{CODE,NAME,EDITION,LIMIT,FEATURES,DURATION,GRACE,PRICE,CURRENCY,DATES}_INVALID`, `SUBSCRIPTION_PLAN_EXISTS`, `SUBSCRIPTION_PLAN_NOT_FOUND`.
- Builder's rules, to confirm: code `^[A-Z][A-Z0-9_]{2,39}$`; duration 1 to 120 months; grace 0 to 365 days; feature codes are free text in capitals until a feature list exists.
