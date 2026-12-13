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

## Built: plan per business, limits (PLT-14, Hub #475, 13-12-2026)
- Table `tenant_subscription` (V202612131300): one row per business, snapshot of the plan's edition, limits, features and grace days; staff read / write, the business reads its own (RLS).
- `GET|PUT /api/v1/platform/customers/{tenantId}/subscription` (`platform.customer.view` / `.manage`, `If-Match` once a row exists): the plan, usage (users, branches, from `platform_customer_usage()`) and `planOptions` (plans on sale today). Staff changes go to `platform_change` (SUBSCRIPTION_SET / SUBSCRIPTION_CHANGE).
- `subscription::api` `EntitlementGuard.requireRoomForOneMore(USERS | BRANCHES, current)`: called by `identity` (inviting a person; counts active users plus open invitations) and `tenancy` (adding a branch, in Settings and in onboarding). No subscription or an empty limit = no limit. 409 `SUBSCRIPTION_LIMIT_REACHED`.
- Error codes: SUBSCRIPTION_PLAN_REQUIRED, SUBSCRIPTION_DATES_INVALID (400), SUBSCRIPTION_PLAN_NOT_ON_SALE (409), PLATFORM_TENANT_NOT_FOUND (404).
- Not built, rules unconfirmed (Prakalya / Nitheesh): expiry, grace and restricted mode (LIC-06), device and bills-a-month limits (the invoice limit type), 90 % warning, trial length, renewal and pro-rata (LIC-10), the business's own plan page (LIC-09), licence keys (LIC-02 to LIC-04).

## Built: plan catalogue (LIC-01, Hub #1282/#1283, 11-12-2026)
- `GET|POST /api/v1/platform/plans`, `PUT /{id}` (If-Match), permission `platform.plan.manage` (MENO staff). Table `plan` (V202612111100), platform realm only by RLS. Changes go to `platform_change` through `platform::api` `PlatformChangeLog`.
- Error codes: `SUBSCRIPTION_PLAN_{CODE,NAME,EDITION,LIMIT,FEATURES,DURATION,GRACE,PRICE,CURRENCY,DATES}_INVALID`, `SUBSCRIPTION_PLAN_EXISTS`, `SUBSCRIPTION_PLAN_NOT_FOUND`.
- Builder's rules, to confirm: code `^[A-Z][A-Z0-9_]{2,39}$`; duration 1 to 120 months; grace 0 to 365 days; feature codes are free text in capitals until a feature list exists.
