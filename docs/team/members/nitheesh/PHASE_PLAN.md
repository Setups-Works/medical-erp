# Nitheesh — phase plan

Do tasks in the **Step** order shown in Marunthagam Hub and in [TASK_ORDER.md](TASK_ORDER.md). Items tagged `[kamesh]` were handed to Kamesh on 25-11-2026 (Hub #457 skeleton, #458 security, #7 tenancy); you review them.

Manager + full-stack. Feature tasks (story → API → screen) for PLT, ADM, ACC, ACX, LIC come from FEATURES.md, plus the backend for DSH, RPT, ANX, CRM, ENG, DLV, OMN (Gokul builds those screens since 25-11-2026) in Marunthagam Hub; this list is the platform and leadership work around them.

## P0 Foundation
- [x] Monorepo folder structure, AGENTS.md files, architecture docs, ADRs
- [x] Study 2 existing pharmacy products: features, flows, pain points (share notes with Prakalya)
- [x] Review BRD for P1–P3 with Prakalya
- [x] Review ER diagram with Kamesh; review wireframes with Meyyarivu
- [x] Run architecture review meeting (day 13); approve Sprint 1 backlog
- [ ] Onboard Gokul (frontend): GitHub and Hub access, CODEOWNERS handle, walk through OWNERSHIP_MATRIX.md and the gokul/ PHASE_PLAN, review the first PR

## P1 Platform core
- [ ] [kamesh] Backend skeleton: Maven project, Spring Modulith, `ArchitectureTest`, `common/error` (Problem Details), `common/web` (page envelope), `common/money`, `common/validation`
- [ ] [kamesh] `security/`: JWT issue/verify, refresh rotation, cookie handling, `PermissionChecker`
- [ ] [kamesh] `tenancy/`: `TenantContextFilter`, Hibernate filter, RLS `SET LOCAL` interceptor, `CrossTenantAccessTest` base
- [ ] `identity` + `audit` modules (users, roles, permissions, audit log)
- [ ] Configuration framework: `tenant_setting`, lookup tables and the `SettingsFacade` (nothing hard-coded, see VALIDATION_AND_BUSINESS_RULES.md)
- [ ] OpenAPI export → `contracts/openapi/marunthagam-api.yaml` → `packages/api-client` generation script
- [ ] Users & roles screens and role permission editor (web `users/`)

## P2 Masters
- [ ] `files` module (signed URLs, MinIO/Azure Blob adapter)
- [ ] Company, branch and settings screens (web `company/`, `branches/`, `settings/`)
- [ ] Number series + tenant settings endpoints and screens
- [ ] Decide the Indian medicine data source and licence (CAT-10, INT-11) from Jeeva's comparison and Prakalya's hit-rate check; record it as an ADR
- [ ] Decide the GSTIN verification provider (PTY-15, INT-17) from Jeeva's comparison: update R-31 in RESEARCHED_ANSWERS.md and `docs/product/GSTIN_FETCH.md`, record an ADR

## P3 Purchase & inventory
- [x] `packages/billing-engine` (decimal.js) passing all test vectors (72 / 72 on 24-11-2026; `pnpm --filter @marunthagam/billing-engine test`)
- [ ] Review the billing-engine code and the 52 extended draft vectors; mark vectors confirmed after Prakalya's hand check and the CA session
- [ ] `reporting` module: report framework (filters, pagination, export, permissions), stock/expiry/purchase report views
- [ ] Inventory dashboard and report API contracts for Gokul's dashboard and reports centre screens

## P4 Retail POS & returns
- [ ] Electron main process: window, preload bridge, printing service, scanner input, auto-update hook (Jeeva packages)
- [ ] Data-source abstraction in web (`online` HTTP / `local` IPC) agreed with Meyyarivu
- [ ] Role-based landing and retail dashboard APIs (`reporting`) for Gokul's dashboard screens
- [ ] `notification` module: email + in-app, alert rules
- [ ] Admin settings screens: payment, printer, notification settings (web `admin/`)
- [ ] Decide the licensing rules (grace days, what restricted mode blocks, soft vs hard invoice limit, first plans and prices) and accept ADR-0015 before LIC work starts in P5 (`docs/architecture/LICENSING.md`)

## P5 Wholesale, finance, offline
- [ ] `modules/sync` (device registration, number-series blocks, push/pull, conflicts) + desktop SQLCipher store and sync engine
- [ ] `payment` module: receipts and payments with allocation; screens (web `payments/`)
- [ ] `accounting` module: chart of accounts, vouchers from events, books, ledgers; screens (web `accounting/`)
- [ ] Financial and wholesale dashboard and customer history (CRM) APIs; screens by Gokul
- [ ] Pilot go/no-go

## P6 Pilot
- [ ] Final accounts (trial balance, P&L, balance sheet, cash flow), Tally export
- [ ] Super-admin console, subscriptions, platform billing
- [ ] Pilot support rota, weekly pilot review, prioritise feedback

## P7 Growth
- [ ] Field-sales and mobile owner app requirements (Prakalya reviews)
- [ ] Mobile architecture ADR (Expo, shared packages), fieldsales module design
- [ ] Accept ADR-0017 (AI assistant): provider, model, client library (RestClient or Spring AI), retention; update AI_ASSISTANT.md and R-52 (after Jeeva's comparison and Prakalya's privacy review)
- [ ] AI assistant design review with Kamesh, Gokul, Jeeva and Ashok: tool list, permissions, redaction, guards, test pack (docs/architecture/AI_ASSISTANT.md)

## P8 Mobile app
- [ ] MF-01 App shell: mobile foundation, docs/mobile/FOUNDATION.md
- [ ] MF-02 Design kit for React Native: mobile foundation, docs/mobile/FOUNDATION.md
- [ ] MF-03 Sign-in and session on a phone: mobile foundation, docs/mobile/FOUNDATION.md
- [ ] MF-04 Menu and home by permission: mobile foundation, docs/mobile/FOUNDATION.md
- [ ] MF-05 Data, errors and the outbox: mobile foundation, docs/mobile/FOUNDATION.md
- [ ] MF-06 Camera, printer and sharing: mobile foundation, docs/mobile/FOUNDATION.md
- [ ] MF-07 Push notifications: mobile foundation, docs/mobile/FOUNDATION.md
- [ ] MF-08 Tests, CI and builds: mobile foundation, docs/mobile/FOUNDATION.md
