# Test strategy

Owner: Ashok. Principle: **the riskier the code (money, stock, tenancy, sync), the more layers test it.**

## Test pyramid

| Level | Tool | Where | Who writes | Runs |
|---|---|---|---|---|
| Unit (domain, calculators, utils) | JUnit 5 + AssertJ; Vitest | `src/test/.../modules/<m>`; `apps/web/tests/unit`, `packages/*/tests` | Developers | Every push |
| Calculation parity | JUnit + Vitest over `contracts/test-vectors/**` | both | Ashok (runner), Prakalya (values) | Every push |
| Integration (API + DB) | Spring Boot Test + Testcontainers (PostgreSQL, Redis) + MockMvc | backend | Developers | Every PR |
| Architecture | Spring Modulith `ApplicationModules.verify()`, ArchUnit | `test/.../architecture` | Nitheesh | Every PR |
| Business scenarios | JUnit scenario tests (multi-module flows) | `test/.../scenarios` | Ashok + Kamesh | Every PR |
| API (black box) | Bruno/Postman collections | `docs/testing/api-collections` | Ashok | Nightly on staging |
| E2E UI | Playwright | `apps/web/tests/e2e` | Ashok (+ devs for happy paths) | PR (smoke) + nightly (full) |
| Performance | k6 | `docs/testing/performance` | Ashok + Jeeva | Each phase gate |
| Security | OWASP ZAP, permission matrix, cross-tenant suite | CI + staging | Ashok | Each phase gate |
| Recovery | Restore drill | staging | Jeeva + Ashok | Monthly |
| UAT | Manual scripts | `docs/business-requirements/uat` | Prakalya | Phase gate |

Coverage gates: backend `service/` + `domain/` ≥ 80 % lines; `billing-engine` ≥ 95 %; frontend logic utils ≥ 70 %.

## Critical scenarios (must be automated before pilot)

| # | Scenario | Level |
|---|---|---|
| 1 | Purchase invoice (incl. free qty, discounts) creates correct batch stock and landed cost | scenario |
| 2 | Sales invoice reduces the right batch (FEFO) | scenario + E2E |
| 3 | Expired batch cannot be sold (online and offline) | scenario + E2E |
| 4 | Sales return restores stock only if saleable; credit note correct | scenario |
| 5 | Purchase return updates stock and supplier balance | scenario |
| 6 | 20 concurrent bills on the last 10 units → no oversell | integration (parallel) |
| 7 | GST correct: intra/inter-state, MRP-inclusive, rounding — all vectors pass | parity |
| 8 | Customer outstanding = invoices − receipts − credit notes | scenario |
| 9 | User of tenant A gets 404 for every tenant B resource | cross-tenant suite |
| 10 | Branch transfer: out = in, in-transit visible, reconciles | scenario |
| 11 | Same `Idempotency-Key` twice → one invoice, same response | integration |
| 12 | Desktop offline 3 days, 500 bills, reconnect → all synced once, conflicts flagged | E2E desktop + scenario |
| 13 | H1 sale without Rx is blocked; register entry created with Rx | scenario + E2E |
| 14 | Posted invoice cannot be edited; reversal creates opposite movements and vouchers | scenario |
| 15 | Vouchers always balance; trial balance totals equal | scenario |
| 16 | AI assistant: a user of tenant A, through questions, crafted tool arguments or injected text, never gets tenant B's data, never triggers a write, and no patient data reaches the LLM provider (P7, AI_ASSISTANT.md §11) | integration + mock LLM |

## Test data

Seeded, synthetic only (`backend/.../db/seed`, `scripts/seed`). Fixed clock in tests (`Clock` bean). No real patient/customer data ever.

## Manual testing

Marunthagam Hub → **QA testing** (`/qa`) lists every page, every endpoint and the end-to-end flows as checks with steps and the expected result. The tester is chosen per row; each check is marked OK, Bug, Blocked or Skipped. A bug opens a card on the **QA bugs** board; when that card is Done the check asks to be tested again. A page whose checks all pass gets its "QA passed" tick. The checks are generated on each Hub build from `PAGES.md`, `apps/web` and the OpenAPI file, so they follow the software; the flows are written by hand in `project-management/src/lib/qa-flows.ts`.

Endpoint checks are sent from the page itself. “Make the test business” (How to test) signs up two made-up businesses on staging: A, set up with a shop, medicines, stock and a bill, which everyone tests in, and B, which must never see A. Each endpoint is then filled in with real ids, versions, dates and keys of A; “Run all checks” sends them and compares the status with the expected one, and the tester still decides OK or Bug. A request staging accepts is remembered for the next tester. Done by hand: “no permission” checks, one-time link tokens, and all screen and flow checks (same sign-in). The address comes from `HUB_QA_API`.

## Defects

Template in [test-cases/](test-cases/). Severity S1–S4 as in Ashok's README. S1 → stop-the-line: fix before other work, regression test mandatory.

## Release recommendation

Per release Ashok publishes `docs/testing/reports/<version>.md`: scope, results by level, open defects, risks, **GO / NO-GO**.
