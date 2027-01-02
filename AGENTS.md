# AGENTS.md — read this first

You are working on **Marunthagam**, a multi-tenant Pharmacy ERP (retail + wholesale) built by **Setups Works**. Seven people build it, each pairing with AI agents. This file is the contract that keeps everyone's code — human or AI — consistent. Folder-level `AGENTS.md` files add detail: **read the one in every folder you touch before you change anything in it.**

> **Source of truth:** GitHub Issues → _what to build and who owns it_ · `docs/` → _how to build it_ · the code → _what exists today_ · `docs/planning/CURRENT_STATE.md` → _what is done_. If they disagree, say so in your PR instead of guessing.

> **🚫 Git rule #1: never commit or push to `main` or `develop`.** Also: **no AI attribution** in commits or PRs: no `Co-Authored-By: Claude` / AI co-author lines, no "Generated with …" footers. The developer who opens the PR is the author. Always create a branch (`feature/<issue#>-name`, `bugfix/…`), push the branch, and open a Pull Request. Merging into `develop` is allowed only through the self-merge gate (§8 step 7); `main` is merged by Nitheesh or Meyyarivu only.

> **Project status: FOUNDATION.** Folders and documentation only. No application code exists yet. Do not generate code until the issue you are working on says so and Sprint 0 is approved (`docs/planning/PHASES.md`).

## 1. What Marunthagam is (one paragraph)

One platform with two editions — **Retail** (counter billing for medical shops) and **Wholesale** (distributors selling to retailers on credit) — sharing masters, batch-wise inventory, GST, accounting, reports and administration. Tenants (pharmacy businesses) have companies and branches. Counter billing must keep working **offline** on the desktop app and sync safely later. Money and stock must always be correct: **data integrity beats speed.** Pharmacy words you will meet are in `docs/product/GLOSSARY.md` — read it once.

## 2. Stack

| Layer | Choice | Where |
|---|---|---|
| Web | Next.js (App Router) as a **static SPA**, React, TypeScript strict, Tailwind v4, shadcn/ui (new-york), TanStack Query, React Hook Form + Zod | `apps/web` |
| Desktop | **Electron** shell that bundles the web build + local SQLite + sync engine (offline billing, printers, scanners) | `apps/desktop` |
| Mobile | **App shell built** (P8, ADR-0036): one Expo app for every role, the sign-in decides the screens | `apps/mobile` |
| Backend | Java 21, Spring Boot 4, **modular monolith** with Spring Modulith, Spring Security, JPA/Hibernate, Flyway | `backend/marunthagam-api` |
| Data | **PostgreSQL 17 (only product database)**, Redis, S3-compatible object storage (MinIO locally, Azure Blob in cloud) | — |
| Shared TS | `ui` (design system), `api-client` (generated from OpenAPI), `types`, `validation`, `billing-engine` (offline GST/pricing maths) | `packages/*` |
| Contracts | OpenAPI spec, golden test vectors for GST/pricing shared by Java and TS, sync protocol | `contracts/` |
| Infra | Docker + Docker Compose everywhere, Nginx, GitHub Actions, Azure VM (student plan), Prometheus/Grafana/Loki, Sentry | `infrastructure/` |

Tooling: **pnpm + Turborepo** for the TypeScript workspaces, **Maven** for the backend.

## 3. Where things go

```
apps/web          Next.js SPA: back office + retail POS + wholesale screens (talks only to marunthagam-api)
apps/desktop      Electron: window, offline SQLite, sync engine, printing, barcode, auto-update
apps/mobile       Phone app for every role: app shell built (MF-01), rules in its AGENTS.md
backend/marunthagam-api  Spring Boot modular monolith (one deployable)
packages/         Shared TypeScript packages
contracts/        API + calculation + sync contracts (language-neutral)
infrastructure/   Docker, Nginx, Azure, monitoring, backup
docs/             Everything a human or agent needs to understand the system
scripts/          Repo tooling (design check, codegen, db helpers)
.claude/agents/   Role sub-agents (backend, frontend, QA, DevOps, BA, reviewer)
```

Full tree with explanations: `docs/architecture/FOLDER_STRUCTURE.md`.

## 4. Architecture rules (non-negotiable)

1. **One backend.** Spring Boot `marunthagam-api` is the only place business rules and data live. Next.js has **no API routes, no server actions, no database access** — it is a client of `/api/v1`.
2. **Module boundaries.** A backend module may use another module **only through its `api` package** (facade interfaces, DTOs, domain events). Never import another module's `domain`, `repository` or `service` classes. `ArchitectureTest` (Spring Modulith) fails the build if you do.
3. **Tenant isolation.** Every tenant-owned row has `tenant_id`; branch-owned rows also have `branch_id`. Tenant comes from the authenticated token, **never** from a request body or header the client controls. PostgreSQL Row-Level Security is the safety net. Every new endpoint gets a cross-tenant access test.
4. **Stock is a ledger.** Stock changes only by inserting `inventory_movement` rows inside the same transaction as the business document (purchase, sale, return, transfer, adjustment). `stock_balance` is a derived cache, reconciled nightly. Never `UPDATE stock SET qty = …`.
5. **Money is exact.** `BigDecimal` in Java, `numeric(18,4)` in SQL (amounts shown at 2 dp), `decimal.js` in TS. **Never `double`/`float`/JS `number` for money or tax.** Rounding rules: `docs/architecture/CALCULATIONS.md`.
6. **Posted documents are immutable.** A posted invoice, purchase or voucher is never edited or deleted — it is reversed with a credit/debit note or reversal entry. Snapshot prices, taxes and party details onto the document.
7. **Idempotency.** Every create/post endpoint for money or stock accepts an `Idempotency-Key`; offline-created documents carry a client-generated UUID. Replays return the original result, never a duplicate.
8. **Same maths everywhere.** GST/pricing/scheme maths lives in Java (`taxation`, `pricing`) and is mirrored in `packages/billing-engine` for offline use. Both must pass every case in `contracts/test-vectors/`. Change the vectors first, then both implementations.
9. **API first.** Changing an endpoint = update the OpenAPI spec (generated by springdoc, committed to `contracts/openapi/marunthagam-api.yaml`), regenerate `packages/api-client`. The frontend never hand-writes request types.
10. **Every write is audited.** Who, when, tenant, branch, before/after for master data and all posted documents (`audit` module).
11. **Secrets never in git.** Only `*.example` env files are committed.
12. **Validate everything, in four layers.** UI (Zod) → API (Bean Validation) → domain rules → PostgreSQL constraints. The UI is never the only check. Rules and field patterns: `docs/architecture/VALIDATION_AND_BUSINESS_RULES.md` (**read it before writing any code**).
13. **Never hard-code business values.** Tax rates, thresholds, discount limits, number formats, states, units, schedules, payment modes and option lists come from configuration tables / tenant settings (effective-dated) or the API. Check **permissions**, never role names (ADR-0014).
14. **PostgreSQL is the only product database** (ADR-0013). Every invariant that can be a constraint (NOT NULL, CHECK, UNIQUE, FK, RLS) is one.
15. **Statutory honesty.** GST features prepare, validate and export; never claim direct filing. Compliance workflows ship only after the rule is confirmed in `docs/compliance/COMPLIANCE.md`.
16. **Don't add dependencies lightly.** Justify new libraries in the PR; anything touching security, money or sync needs the tech lead.

## 5. Code conventions

**Java**
- Package per module: `com.setupsworks.marunthagam.modules.<module>.{api,web,service,domain,repository,mapper}`. Template: `backend/marunthagam-api/AGENTS.md`.
- Controllers are thin (validate → call service → map). Services own transactions (`@Transactional` on the service method). Entities never leave the module — map to DTOs (MapStruct).
- Request DTOs are Java `record`s with Bean Validation. Errors are RFC 9457 Problem Details via `common/error`.
- Constructor injection only. No field `@Autowired`. No Lombok `@Data` on entities.

**TypeScript**
- `strict`, no `any` (use `unknown` and narrow). Validate forms with Zod schemas from `packages/validation`.
- Server data only through TanStack Query hooks in `features/<name>/queries.ts`. No `useEffect` fetching, no `useState` copies of server data.
- Components `PascalCase.tsx`, everything else `camelCase.ts`. One component per file.

**Everyone**
- Comments explain _why_, not _what_. Small functions. Match the surrounding style.
- Never log secrets, passwords, tokens or patient/prescription details.
- User-facing errors are friendly ("Couldn’t save the invoice."); details go to logs/Sentry.

## 6. UI rules

**Read `docs/design/DESIGN_LANGUAGE.md` before building any screen.** "Paper and ink": near-monochrome, hairline borders, almost no shadow, Geist font, tokens only (no raw hex, no `bg-white`, no `gray-*`), works in Light / Dark, shadcn components from `packages/ui`, lucide icons only. POS screens must be **fully keyboard-operable** (F-keys, barcode-first). Every screen works at 1280 px (counter PCs) and 375 px.

## 7. Database rules

- New schema = a new Flyway file `backend/marunthagam-api/src/main/resources/db/migration/V<yyyyMMddHHmm>__<what>.sql`. **Never edit an applied migration.**
- Every tenant table: `tenant_id uuid not null`, RLS policy, index starting with `tenant_id`, `created_at/created_by/updated_at/updated_by`, `version` (optimistic lock).
- Primary keys are UUIDv7 (time-ordered; safe to generate offline). Human document numbers (INV/24-25/000123) are separate, per branch + financial year.
- Update `docs/database/DATA_MODEL.md` in the same PR.

## 8. Workflow (humans and agents)

1. Take a **GitHub Issue**. Read it fully: business rule, acceptance criteria, test notes. No issue → ask, don't invent scope.
2. Branch from `develop`: `feature/<issue#>-short-name`, `bugfix/…`, `hotfix/…` (from `main`).
3. Read the `AGENTS.md` of every folder you'll touch. For size M/L, write a short plan in the issue first.
4. Small commits with Conventional Commits (`feat(inventory): …`). Run `pnpm sync:develop` before you open the PR and again whenever another PR merges; the rules for shared files are in `docs/team/CONFLICT_FREE_COLLABORATION.md` (§5, §11).
5. Tests: business rules need unit tests; endpoints need integration tests (Testcontainers) **including a cross-tenant test**; money/stock flows need a scenario from `docs/testing/TEST_STRATEGY.md`.
6. Run locally: `./mvnw verify` (backend, includes `AgentGuardsTest`: every writing service audits, every tenant endpoint has a cross-tenant test), `pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:hygiene` (frontend; `check:hardcode` also scans the backend for GST rates, state / schedule lists, role-name checks and float money).
7. Update docs you made stale: folder `AGENTS.md`, `docs/planning/CURRENT_STATE.md`, `DATA_MODEL.md`, ADR if you made an architectural decision.
8. Open a PR with the template, link `Closes #n`. CODEOWNERS review + green CI + (for releases) QA sign-off.

Full process: `docs/team/WORKFLOW.md`. How to work with AI agents: `docs/team/AI_WORKFLOW.md`.

### Building a page (page-wise development)

We deliver **one page at a time, end to end: one developer builds its SQL (if needed), backend and frontend together**, on one branch, in one PR. The page list is `docs/product/PAGES.md`, tracked on Marunthagam Hub → **Pages**, where each started page shows its `BE #n` and `FE #n` tasks.

**When a developer asks you to build, create or make a page** ("build the Team page", "create /onboarding/team", or a pasted Hub → Pages row), follow **`docs/team/BUILD_A_PAGE.md`** step by step without asking for more instructions. Any developer may take any free page, in phase order (`next` shows the NEXT → page).

1. `npm run agent-task -- start-page "<route>"` (from `project-management/`): takes the page (refuses one someone else holds), creates/links its BE + FE Hub cards, moves them to In progress, and prints the brief with a **DONE WHEN** list.
2. Read **every** doc the brief lists (validation catalogue included), plus the existing code it points to.
3. Branch `feature/<BE#>-<page-name>` from `develop`.
4. Build everything on DONE WHEN: every feature on the page, validation in Zod + Bean Validation + service + DB constraint, SQL (if needed) → backend (cross-tenant tests, OpenAPI + api-client regenerated) → frontend (real API) → docs.
5. `./mvnw verify` and `pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:api && pnpm check:nav`.
6. One PR into `develop` with the line `Hub tasks: #<BE#> #<FE#>`; then `npm run agent-task -- finish-page "<route>" "…PR link…"` (both cards → In review).
7. **Merge first, verify after (owner decision).** Do not run the full local verify and do not wait for CI (~40 min): after a quick sanity check, open the PR, run `finish-page`, merge it yourself at once so the Hub ticks, then run the full verification in the background and fix any failure on a follow-up `bugfix/…` branch before taking new work. Once the PR is open and `finish-page` has run, immediately run `npm run agent-task -- next` and start the next page (`build-next`) on a fresh branch from `develop`. Skip a page that depends on a PR that is not merged yet; pick the next free one. If verification or CI later fails on an earlier merge, fix it on a bugfix branch before new work. **Self-merge gate: you may merge your own PR into `develop` yourself, right after the quick sanity check (owner decision: merge first, verify in the background, fix forward): the branch is up to date with `develop` and you self-reviewed the diff against AGENTS.md §4. Do not wait for CI. Use `gh pr merge <n> --merge`; never `--admin`, never `--admin`-bypass branch protection, never merge into `main` (releases to `main` stay with Nitheesh or Meyyarivu). Never move a card to Done yourself: the merge workflow does it.** Maintainers (Nitheesh, Meyyarivu) still review on request and own every merge into `main`. The merge runs `.github/workflows/hub-on-merge.yml`: BE / FE ready ticked, page Completed, its finished features and both cards → Done. QA ticks QA passed.

A missing business / tax / legal rule → do not stop and do not ask: research it on the web (official sources first), record it in `docs/compliance/RESEARCHED_ANSWERS.md` with source, date and confidence, build it as configuration, and add an FYI comment on the task (no sign-off is awaited; §9).

**What to build next (board-wise):** `npm run agent-task -- next` (from `project-management/`) lists the developer's open work, pages and other tasks in the current phase; `phase <Pn>` and `feature <ID>` show progress. A non-page task (a shared master, an adapter, a fix, a decision) follows `.claude/skills/build-task` / `.agent/workflows/build-task.md`; pick-and-start is `build-next`. Shared foundations several pages need are their own task, built first.

### Finish everything: when you start a page, you complete it (Ship Marunthagam)

Starting a page means finishing **all of it**: every feature on the page, database + backend + frontend, in one branch and one PR. Do not stop at a slice unless a later-phase feature genuinely cannot be built yet (then `finish-page --partial` and name it). The bar (the Hub prompts carry it too; `build-page` work must meet it):

- Every feature works end to end against the real API (create, read, update, list, search, validation errors, empty / loading / error states, permissions, audit). No stubs, TODOs, placeholder data or mock-only code.
- Migration with RLS, endpoints with a cross-tenant test, screen wired through the generated `api-client`; OpenAPI regenerated.
- Four-layer validation; **nothing hard-coded** (`pnpm check:hardcode` and `check:hygiene` green); money exact, stock ledger-based, posted documents immutable; counter billing works offline with client UUIDs and idempotency keys.
- Unit tests for every rule, an integration test per endpoint, a Playwright spec per page, none skipped; keyboard operable, 1280 and 375 wide, light and dark.
- Docs updated (folder `AGENTS.md`, `CURRENT_STATE.md`, `DATA_MODEL.md`); DONE WHEN ticked honestly.
- A rule you cannot confirm: research the web, record in `RESEARCHED_ANSWERS.md`, build it as configuration (confidence C defaults OFF), add an FYI comment. Never stop, never wait for sign-off.

When the PR is open and `finish-page` has run, take the next free page (`npm run agent-task -- next`) and repeat until none is left. You merge your own PR into `develop` once CI is green (self-merge gate, §8 step 7); the merge workflow ticks the Hub, and you never move a card to Done by hand. Maintainers use Hub → Pages + prompts (Accept page, Sync features) only to fix drift, and they own merges into `main`; the Hub shows "Software build complete" only when every page and feature is Implemented. After that, the release gates (QA, security, compliance, offline sync, data, deploy, pilot) are signed off by their owners. Skills (what to say to get what): `docs/team/SKILLS.md`. Step-by-step runbook for one page: `docs/team/PAGE_RUNBOOK.md`. Plan, prompts and gates: `docs/team/SHIP_MENO.md`, `docs/team/AGENT_PROMPTS.md`; Hub pages `/ship` and `/ship/pages` (one copyable prompt per page, plus a finish-everything prompt).

### Keep Marunthagam Hub (PMS) updated — automatically

When the developer gives you a **Hub task number** (`#512`, "task 512"), you keep its card up to date yourself, without being asked again. Run these from `project-management/` (full rules: `docs/team/AGENT_TASK_WORKFLOW.md`):

| When | Run |
|---|---|
| Before anything else | `npm run agent-task -- show <n>` (unclear or a missing rule → `comment` the question, mention the owner, stop) |
| You begin work | `npm run agent-task -- start <n>` |
| A checklist item is really finished (code + tests + docs) | `npm run agent-task -- check <n> <item…>` |
| Plan agreed, blocker hit, PR opened | `npm run agent-task -- comment <n> "short, factual"` |
| PR open and checks green | `npm run agent-task -- review <n> "what changed · PR link · how verified · open points"` (a page: `finish-page`) |
| PR merged | Automatic: put `Hub tasks: #<n>` in the PR; `hub-on-merge.yml` moves the cards to Done (by hand, Nitheesh or Meyyarivu: `merged <n> --pr <url>`) |

- Never move a task to **Done** yourself: the merge of its PR does.
- Anyone may start, check, review and tick any card; assignment is not a gate (`HUB_AGENT_AS` in `project-management/.env.local` only says who is acting); `comment` works on any card, so findings from an accept or review always land on the card. If `.env.local` is missing, tell the developer to set it up; don't create one with guessed values.
- No secrets, connection strings or patient/customer data in comments.
- After `review`, do not wait for CI or review: continue with the next task (`npm run agent-task -- next`, then `build-next`), unless it depends on an unmerged PR.

## 9. Agents: what you must never do

- Never commit to `main` or `develop` directly, force-push shared branches, or merge into `main` (merging your own PR into `develop` only through the self-merge gate, §8 step 7).
- Never end a run with only an audit or gap list. A gap you find in a page (feature not Done, action disabled or missing, even when the Hub says Completed) is built in the same run, prerequisites first (a sales return and credit note, another page, a provider adapter). "Risky", "large" and "belongs to another page" are not reasons to stop; build it the §4 way.
- Never run `git rm`, `git reset`, `git checkout -- .`, `git restore .`, `git clean` or `git branch -D` in the developer's checkout, and never touch uncommitted files or branches you did not create. Isolate with `git worktree add` on a new branch and remove only what you made.
- Never edit an applied migration, a posted-document rule, or `contracts/test-vectors` without the issue explicitly saying so.
- Never disable a failing test, lower coverage gates, or add `@Disabled`/`.skip` to get green.
- Never touch production data or Azure resources. Infra changes go through PRs to `infrastructure/`.
- Never end a run with a question or an offer to continue, and never stop before the page is fully done: anything you do not know, search the web yourself (official sources first), decide, and say what you decided in the PR. A confidence-C rule ships OFF; that choice is never yours to flip.
- Never invent pharmacy or tax rules **without a source**. If a rule isn't in `docs/` or the issue, research it yourself: check `docs/compliance/RESEARCHED_ANSWERS.md`, then the web (official sources first: GST portal / CBIC, CDSCO and state drug control, gazette; generic queries only, never project or patient data). Record the answer there with source URL, date and confidence (A primary source read · B several consistent secondary sources · C single or conflicting), build it as **configuration** (never a constant in code; confidence C or conflicting sources ship OFF by default behind a tenant setting), keep the ⚠ on its source row as a note, and add a short FYI comment on the task. You decide; no sign-off is awaited and nothing waits for anyone. The PR says "researched, decided by the AI".
- Never put real customer, patient or prescription data in fixtures, tests, prompts or screenshots.

## 10. Map of the docs

| Need | Read |
|---|---|
| What we're building, features by phase | `docs/product/VISION.md`, `docs/product/FEATURES.md` |
| Pharmacy terms (PTR, scheme, Schedule H1…) | `docs/product/GLOSSARY.md` |
| **How a pharmacy works, end to end (start here if new)** | `docs/product/HOW_A_PHARMACY_WORKS.md` |
| **Learning guide (HTML, simple English, calculators, searchable glossary / features / screens)** | `docs/guide/marunthagam-learning-guide.html` (generated by `scripts/docs/build_learning_guide.py`) |
| **Developer guide (HTML: concepts in code, every field with why, request / response JSON, errors, FE + BE work, all pages with API)** | `docs/guide/marunthagam-developer-guide.html` (generated by `scripts/docs/build_developer_guide.py`; also Hub → Learn → Developer guide) |
| System design + diagrams | `docs/architecture/ARCHITECTURE.md` |
| Backend module catalogue + dependencies | `docs/architecture/MODULES.md` |
| **Backend implementation guide (pipeline, engine twin, modules, error codes)** | `docs/architecture/BACKEND_IMPLEMENTATION.md` |
| Researched legal / tax answers, sign-off sheets | `docs/compliance/RESEARCHED_ANSWERS.md`, `docs/compliance/signoff/` |
| Offline + sync | `docs/architecture/OFFLINE_SYNC.md` |
| **Mobile app: plan, foundation, screens, how to build one** | `docs/mobile/MOBILE_APP_PLAN.md`, `FOUNDATION.md`, `SCREENS.md`, `BUILD_A_SCREEN.md` (Hub → Mobile app, `npm run agent-task -- mobile`) |
| AI assistant (P7: shared LLM, read-only tools, tenant safety) | `docs/architecture/AI_ASSISTANT.md`, ADR-0017 |
| Multi-tenancy | `docs/architecture/MULTI_TENANCY.md` |
| GST / pricing / rounding maths | `docs/architecture/CALCULATIONS.md` |
| **Validation rules, no hard-coding** | `docs/architecture/VALIDATION_AND_BUSINESS_RULES.md` |
| Every page, its route, phase and owners | `docs/product/PAGES.md` |
| **Finish a phase (pages + features + board all Done)** · **Nitheesh: review and merge PRs** | `docs/team/PHASE_CLOSEOUT.md` (Hub → Build plan, `close-phase` and `review-merge` skills) |
| **Build a page end to end (SQL + backend + frontend, one PR)** | `docs/team/BUILD_A_PAGE.md` (`npm run agent-task -- start-page "<page>"`) |
| **Finish the whole software: every page, the "complete" bar, per-page prompts, release gates** | `docs/team/SHIP_MENO.md`, `docs/team/AGENT_PROMPTS.md` (Hub → Ship Marunthagam, Pages + prompts) |
| Roles and their dashboards | `docs/product/ROLES_AND_DASHBOARDS.md` |
| Who owns which module / screen | `docs/team/OWNERSHIP_MATRIX.md` |
| App sidebar | `docs/design/NAVIGATION.md` |
| Every WhatsApp message, its values and wording | `docs/product/WHATSAPP_MESSAGES.md` |
| Tables and conventions | `docs/database/DATA_MODEL.md` |
| REST conventions | `docs/api/API_GUIDELINES.md` |
| Security | `docs/security/SECURITY.md` |
| Tests | `docs/testing/TEST_STRATEGY.md` |
| Deploy to Azure | `docs/deployment/AZURE_DEPLOYMENT.md` |
| Team, ownership, process | `docs/team/*` |
| Phases, sprints, what's done | `docs/planning/*` |
| Why we decided X | `docs/decisions/` (ADRs) |
| Legal / pharmacy compliance | `docs/compliance/COMPLIANCE.md` |
