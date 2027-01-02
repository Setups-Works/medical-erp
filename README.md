# Marunthagam — Pharmacy Management, Simplified

**Marunthagam** is an enterprise pharmacy ERP for **retail medical shops**, **wholesale distributors** and **pharmacy chains** in India: one multi-tenant platform with Retail and Wholesale editions, batch-wise inventory, GST, accounting, compliance registers and offline-capable counter billing. It runs on the web, as a desktop app for the counter, and as a phone app that is now being built. Built by **Setups Works**.

| | |
|---|---|
| **Status** | P0 to P7 (API, web and desktop): 488 of 490 features are done on the Hub as of 2 January 2027, with the last pages and the phase sign-offs open. P8 (mobile app) is in progress. Details: [CURRENT_STATE.md](docs/planning/CURRENT_STATE.md) |
| **Repository** | https://github.com/Setups-Works/medical-erp |
| **Team board** | Marunthagam Hub: https://setupsworks-pms.vercel.app (sign in with your team email) |
| **Scope** | 517 features · 410 pages · 10 default roles · 9 phases (P0–P8) |
| **Pilot target** | End of P5 (≈ June 2027), see [PHASES.md](docs/planning/PHASES.md) |

---

## Contents

- [What Marunthagam does](#what-marunthagam-does)
- [Architecture at a glance](#architecture-at-a-glance)
- [Mobile app](#mobile-app)
- [Repository layout](#repository-layout)
- [Getting started](#getting-started)
- [How we work](#how-we-work)
- [Team and ownership](#team-and-ownership)
- [Documentation map](#documentation-map)
- [Marunthagam Hub (project management)](#marunthagam-hub-project-management)

---

## What Marunthagam does

| Area | Highlights |
|---|---|
| Retail POS | Keyboard-first billing, barcode, FEFO batch picker, split payments, prescriptions for scheduled drugs, thermal printing, **offline billing** on the desktop app |
| Wholesale | Orders → pick → invoice, price lists, schemes and free quantity, credit limits, dispatch, e-invoice and e-way bill preparation |
| Purchase & inventory | PO, GRN, purchase entry and CSV import, batch and expiry tracking, movement ledger, transfers, stock audit, reorder |
| Returns | Sales/purchase returns, inspection, expiry and breakage claims, credit/debit notes |
| Finance | Double-entry ledger posted automatically, receipts, payments, books, bank reconciliation, final accounts, Tally export |
| GST & compliance | Tax calculation, HSN summary, GSTR-1/3B preparation and export, ITC, Schedule H/H1/X registers, licences |
| Reports & dashboards | Role-based dashboards, report centre with filters and exports, branch comparison |
| Mobile app | One phone app for owners, shops, distributors, salesmen and delivery staff ([in progress](#mobile-app)) |
| Administration | Companies, branches, warehouses, users, roles and permissions, approvals, audit logs, imports/exports, subscriptions |

Full catalogue: [FEATURES.md](docs/product/FEATURES.md) · every screen: [PAGES.md](docs/product/PAGES.md) · roles: [ROLES_AND_DASHBOARDS.md](docs/product/ROLES_AND_DASHBOARDS.md).

## Architecture at a glance

```mermaid
flowchart LR
    web["Web app<br/>Next.js static SPA"] --> api
    desk["Desktop app<br/>Electron + SQLite offline"] --> api
    phone["Mobile app<br/>Expo, one app for every role"] --> api
    api["marunthagam-api<br/>Spring Boot modular monolith"]
    api --> pg[("PostgreSQL 17<br/>only product database")]
    api --> blob[("Object storage<br/>files")]
```

| Layer | Technology |
|---|---|
| Web | Next.js (static export), React, TypeScript, Tailwind v4, shadcn/ui, TanStack Query, React Hook Form + Zod |
| Desktop | Electron, encrypted SQLite offline store, sync engine, receipt and label printing |
| Mobile | Expo SDK 58, React Native, Expo Router, TanStack Query, encrypted SQLite outbox |
| Backend | Java 21, Spring Boot 4, Spring Modulith, Spring Security, JPA, Flyway |
| Data | **PostgreSQL 17** (shared schema + row-level security), S3-compatible or Azure Blob storage |
| Hosting | API on Azure App Service, web on Vercel, GitHub Actions. A VM with Docker Compose, Nginx and monitoring is the later target ([ADR-0018](docs/decisions/0018-azure-app-service.md)) |

Non-negotiables: tenant isolation, stock only through movements, exact money (`BigDecimal` / decimal.js), immutable posted documents, **four-layer validation and no hard-coded business values** ([VALIDATION_AND_BUSINESS_RULES.md](docs/architecture/VALIDATION_AND_BUSINESS_RULES.md)). Details: [ARCHITECTURE.md](docs/architecture/ARCHITECTURE.md).

## Mobile app

One app in [`apps/mobile`](apps/mobile/README.md) for everyone. The menu comes from the person's permissions and edition, so there is no separate app per role ([ADR-0036](docs/decisions/0036-one-mobile-app-for-every-role.md)).

| For | Main work on the phone |
|---|---|
| Owner or manager | See the day, approve, read reports |
| Retail shop | Bill, return, buy, count, order stock |
| Distributor office | Confirm orders, invoice, dispatch |
| Salesman | Visit retailers, take orders, collect money |
| Delivery staff | Deliver and prove it |

**Where it stands**

- **Built:** the foundation (MF-01 to MF-08), which covers the design kit, sign-in and app lock, menu and home, offline outbox, camera scanning, Bluetooth printing, push, tests and build settings. Also the sign-in screens and creating a new shop. Setting up the shop on the phone is being built.
- **Next:** the rest of the 27 planned screens, such as billing, stock, orders, deliveries and reports. Until then the menu marks them "Soon" in test builds.
- **Not checked yet:** a real phone, a real printer, a real push and a store build.

**Try it** with Expo Go (SDK 58) on a phone on the same Wi-Fi:

```bash
pnpm install
cp apps/mobile/.env.example apps/mobile/.env.local   # set EXPO_PUBLIC_API_URL
pnpm --filter mobile dev                             # scan the QR code
```

On a phone, `localhost` is the phone itself: use the staging API or your computer's Wi-Fi address. Bluetooth printing, saved offline data and push need a development build; see the [mobile README](apps/mobile/README.md).

Plan: [MOBILE_APP_PLAN.md](docs/mobile/MOBILE_APP_PLAN.md) · screens: [SCREENS.md](docs/mobile/SCREENS.md) · build one: [BUILD_A_SCREEN.md](docs/mobile/BUILD_A_SCREEN.md) · releases: [mobile-release.md](docs/runbooks/mobile-release.md).

## Repository layout

```
apps/web                  Next.js SPA: back office, POS, wholesale (talks only to marunthagam-api)
apps/desktop              Electron: offline billing, printers, scanners, auto-update
apps/mobile               Expo phone app for every role
apps/marketing            Public website
apps/whatsapp-gateway     Optional WhatsApp linked-phone service, off by default
backend/marunthagam-api   Spring Boot modular monolith (31 modules)
packages/                 Shared TypeScript: ui, api-client, types, validation, billing-engine, config
contracts/                OpenAPI spec, GST and pricing test vectors, sync protocol, reference data
infrastructure/           Docker, Nginx, Azure, monitoring, backups, env examples
project-management/       Marunthagam Hub: the team's board (Next.js + MongoDB, separate from the product)
scripts/                  Repo tooling (API client, design and hard-coding checks, page catalogue, mobile tokens)
docs/                     Product, architecture, design, data, API, mobile, security, testing, team, planning, ADRs
```

Full tree: [FOLDER_STRUCTURE.md](docs/architecture/FOLDER_STRUCTURE.md).

## Getting started

New to the team? Follow [ONBOARDING.md](docs/team/ONBOARDING.md), then read [AGENTS.md](AGENTS.md) and your own folder in [docs/team/members/](docs/team/members/README.md).

You need Node.js 22+ with corepack (pnpm), JDK 21 and Docker Desktop.

```bash
git clone https://github.com/Setups-Works/medical-erp.git
cd medical-erp
git checkout develop
corepack enable
pnpm install
```

**Web, without a backend.** The example settings answer every request with mock data in the browser:

```bash
cp apps/web/.env.example apps/web/.env.local
pnpm dev:web                      # http://localhost:3000
```

**API.** Start the database, then follow the [backend README](backend/marunthagam-api/README.md) for the first user and the other settings:

```bash
cp .env.example .env              # local values only, never commit
docker compose up -d              # PostgreSQL, Redis, Mailpit
cd backend/marunthagam-api
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Swagger UI is then at http://localhost:8080/swagger-ui.html. To use this API from the web app, set `NEXT_PUBLIC_API_MOCKING=off` in `apps/web/.env.local`.

**Desktop:** keep `pnpm dev:web` running and, in another terminal, run `pnpm --filter desktop dev`. **Phone:** see [Mobile app](#mobile-app).

**Checks**

```bash
pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:hygiene
cd backend/marunthagam-api && ./mvnw verify
```

Environment templates for every environment: [infrastructure/env/](infrastructure/env/README.md).

## How we work

- **Never push to `main` or `develop`.** Branch from `develop` (`feature/<task#>-name`), push the branch and open a Pull Request into `develop`. After reviewing your own diff you may merge it there; only Nitheesh or Meyyarivu merge into `main`. The rules are in [AGENTS.md](AGENTS.md) §8.
- **No AI attribution** in commits or PRs (no `Co-Authored-By` AI lines, no "Generated with" footers). The developer is the author.
- **Conventional Commits**: `feat(inventory): add FEFO batch selection`.
- **Contract first**: backend merges the API contract before the frontend builds against it ([CONFLICT_FREE_COLLABORATION.md](docs/team/CONFLICT_FREE_COLLABORATION.md)).
- **AI agents** follow [AGENTS.md](AGENTS.md) and [AI_WORKFLOW.md](docs/team/AI_WORKFLOW.md); role agents live in `.claude/agents/`.
- **Every task** lives in Marunthagam Hub with a description, checklist and owner.

## Team and ownership

| Member | Role | Owns |
|---|---|---|
| Nitheesh | Tech Lead & Full-stack Engineer (manages the team) | Backend for platform, finance, reports, CRM, sync and mobile; admin, finance and licensing screens; architecture; releases |
| Kamesh | Backend Engineer | Catalog, parties, pricing, purchase, inventory, sales, returns, compliance and GST modules |
| Meyyarivu | Frontend Lead + QA + Repository Maintainer | Design system, app shell, POS, purchase, inventory and wholesale screens; mobile design kit and screens |
| Ashok | QA Lead + Frontend | Test strategy, critical scenarios, release recommendation; medicine master, parties, returns and compliance screens; mobile tests |
| Gokul | Frontend Engineer | Pricing, GST, dashboards, reports, CRM, delivery and online channel screens |
| Prakalya | Business Analyst + QA (part-time) | Requirements, stories, workflows, UAT; QA for masters, parties, returns, compliance and CRM |
| Jeeva | DevOps Engineer | Infrastructure, CI/CD, monitoring, backups, desktop packaging, mobile builds and signing |

Single source of truth: [OWNERSHIP_MATRIX.md](docs/team/OWNERSHIP_MATRIX.md) · RACI: [TEAM_AND_OWNERSHIP.md](docs/team/TEAM_AND_OWNERSHIP.md).

## Documentation map

| Need | Read |
|---|---|
| Rules for humans and AI agents | [AGENTS.md](AGENTS.md) |
| Vision, features, pages, roles, glossary | [docs/product/](docs/product/) |
| Architecture, modules, offline sync, tenancy, calculations, validation | [docs/architecture/](docs/architecture/ARCHITECTURE.md) |
| Design language and sidebar | [DESIGN_LANGUAGE.md](docs/design/DESIGN_LANGUAGE.md), [NAVIGATION.md](docs/design/NAVIGATION.md) |
| Mobile app: plan, foundation, screens | [docs/mobile/](docs/mobile/MOBILE_APP_PLAN.md) |
| Data model (PostgreSQL) and API | [DATA_MODEL.md](docs/database/DATA_MODEL.md), [API_GUIDELINES.md](docs/api/API_GUIDELINES.md) |
| Security, testing, deployment | [SECURITY.md](docs/security/SECURITY.md), [TEST_STRATEGY.md](docs/testing/TEST_STRATEGY.md), [AZURE_DEPLOYMENT.md](docs/deployment/AZURE_DEPLOYMENT.md) |
| Phases, readiness, current state | [PHASES.md](docs/planning/PHASES.md), [PRODUCTION_READINESS.md](docs/planning/PRODUCTION_READINESS.md), [CURRENT_STATE.md](docs/planning/CURRENT_STATE.md) |
| Decisions | [docs/decisions/](docs/decisions/README.md) |
| Compliance research | [COMPLIANCE.md](docs/compliance/COMPLIANCE.md) |

## Marunthagam Hub (project management)

[`project-management/`](project-management/README.md) is the team's own board, deployed at **https://setupsworks-pms.vercel.app**. It imports this repository's plan (phases, member plans, features, pages, QA, compliance, runbooks) into boards and tasks, with live updates, comments, @mentions, notifications, team progress and Features / Pages checklists. When every task in the Hub is Done, Marunthagam is in production.

---

Marunthagam supports a licensed pharmacy's record-keeping; it does not replace the pharmacist's legal responsibilities. The original planning document is kept at [base-plan.md](base-plan.md).

© Setups Works
