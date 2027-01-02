# Ship Marunthagam: the simple plan to finish the whole software

**Step-by-step for one page (what the AI follows after a developer pastes the prompt): [PAGE_RUNBOOK.md](PAGE_RUNBOOK.md).**

One page to read, one Hub page to watch (**Hub → Ship Marunthagam**), four prompts to paste. This does not replace the detailed playbooks; it tells you which one to use and when.

## The idea

Marunthagam is finished when three tracks are full for every phase P0 to P8:

| Track | Done when |
|---|---|
| Pages | every page in `docs/product/PAGES.md` is **Completed** (BE ready, FE ready, QA passed) |
| Features | every feature card is **Done** (a feature is Done only when **all** its pages are Completed) |
| Board | every other card (foundation, decisions, QA, compliance) is **Done** |

The Hub computes this live; **Ship Marunthagam** shows it for the whole software, and **Build plan** shows it per phase.

## The loop (5 steps, repeat)

1. **Take**: paste the Builder prompt. It runs `npm run agent-task -- next` and takes the first free page, so nobody collides.
2. **Build**: one page, end to end (SQL, backend, frontend, tests, docs), one branch. Playbook: `docs/team/BUILD_A_PAGE.md`.
3. **Open the PR** into `develop` with `Hub tasks: #BE #FE`, run `finish-page`. Start the next page on a fresh branch while CI runs.
4. **Merge**: when every CI check is green and you self-reviewed, **you merge your own PR into `develop`** (self-merge gate below). The merge workflow ticks BE / FE ready and moves the cards to Done. Nitheesh or Meyyarivu merge into `main` and run `review-merge` when a PR needs a second look.
5. **Close**: Closer prompt (`close-phase` skill): sync features, accept full pages, build what is missing, until the gate is open.

## Who does what

| Person | Prompt | Never |
|---|---|---|
| Every developer (with their AI) | **Builder** | merge into `main`, merge with a red or pending check or `--admin`, commit to `main` / `develop` directly, move a card to Done |
| Nitheesh, Meyyarivu | **Merger**, **Closer** | merge a PR that fails the checklist below |
| Anyone | **Auditor** (read-only) | change code |
| `@prakalya` | signs off researched rules in `docs/compliance/signoff/` | |

**After you open your PR**, the checklist is: PR titled as the brief printed · `finish-page` ran · CI failing? fix it on your branch before taking new work · once CI is green you merged it into `develop` yourself · you started the next free page. See the self-merge gate below; the Hub does the ticking, so a merge is one command.

## Self-merge gate (owner decision, 2026-12-18)

Self-merge gate (owner decision): you may merge your own PR into `develop` yourself, but only when ALL CI checks are green, the branch is up to date with `develop`, you self-reviewed the diff against AGENTS.md §4, and no review comment is unresolved. Use `gh pr merge <n> --merge`; never `--admin`, never bypass a failing or pending check, never merge into `main` (releases to `main` stay with Nitheesh or Meyyarivu). Never move a card to Done yourself: the merge workflow does it.

Branch protection or required checks on GitHub still apply; if the merge is refused, fix the cause, never route around it.

## Merge checklist (every developer's AI before it merges)

- DONE WHEN list ticked honestly; a partial slice says what is not built and keeps its page open.
- Module boundaries respected; tenant isolation, RLS, and a **cross-tenant test** for every new endpoint.
- Stock changes only as ledger rows; money is exact; posted documents immutable; every write audited.
- Four-layer validation; **nothing hard-coded** (`pnpm check:hardcode` green); permissions, never role names.
- OpenAPI and `packages/api-client` regenerated; `DATA_MODEL.md` and folder `AGENTS.md` updated.
- CI green, branch up to date with `develop`, no AI attribution in commits or PR.

## Questions and missing rules: the agent does not stop

1. Look in `docs/compliance/RESEARCHED_ANSWERS.md` and `RULES_TO_CONFIRM.md`.
2. Not there: search the web, official sources first (GST portal / CBIC, CDSCO and state drug control, gazette, Income Tax department). Generic queries only; never project, customer or patient data.
3. Record the answer in `RESEARCHED_ANSWERS.md` with URL, date and confidence (A primary source read · B several consistent secondary · C single or conflicting).
4. Build it as **configuration** (effective-dated table or tenant setting), never a constant. Confidence C ships OFF by default.
5. Comment on the Hub card for `@prakalya` to sign off. The PR says "researched, awaiting sign-off".

## Why features stay open after their pages are built (P3 example)

A feature tagged for an early phase can list a page from a later phase (for example PRC-01 is tagged P3 but its only page, `/purchase/invoices/new`, is P6). The feature stays open until that page is Completed. The **Build these pages first** list on Ship Marunthagam ranks open pages by how many features each holds. Two ways to clear them: build that page now, or re-tag the feature to the page's phase in `docs/product/FEATURES.md`. Never tick a feature to make a number green.

## One prompt per page

**Hub → Pages + prompts** (`/ship/pages`) lists every page of every phase with its features and state. Each page has a **Copy prompt** button: a prompt that makes the AI audit the page, then build every open feature on it in one branch and one PR (source: `pageAllFeaturesPrompt` in `project-management/src/lib/ship.ts`). Filter by phase, search by page, route or feature id.

## One list, one definition of done

**Hub → Pages + prompts** shows the same three tracks as **Build plan** (pages, features, board cards), read from one source (`src/lib/reports.ts`), so the numbers always match. It lists every page with its features and a prompt, and every open board card (foundation, decisions, QA, compliance) with a prompt. When every page, every feature and every board card is Implemented, the banner turns green: the build is complete and Build plan's phase gates are open. The release gates then decide when it is complete. A feature of phase P3 can sit on a P5 to P7 page, so a phase tab lists the pages that hold that phase's open features too.

## One prompt per page (build and accept)

Every page has a single **Copy prompt** button, because we build with AI only. The prompt checks the page's state first: not built or partly built → it builds the rest; built and merged but not yet Completed → it verifies the page (screen on the real API, endpoints, migration, cross-tenant test, Playwright spec, no stubs, nothing hard-coded, DONE WHEN ticked) and runs `complete-page` and `sync-features`, or comments exactly what is missing; already Completed → nothing to do. `complete-page` only works when the AI runs as Nitheesh or Meyyarivu (`HUB_AGENT_AS`); any other developer's AI comments `@nitheesh this can be accepted` after the evidence. A partial slice is never accepted. Skill: `accept-page`. Admins keep a manual **Accept page…** button as a fallback.

## Realtime ticks

Pages + prompts updates without a reload. The merge workflow, `finish-page`, `complete-page` and every tick write to MongoDB; the Hub watches those collections (change streams) and pushes each change to every open tab, so a page moves *Building → In review → Implemented* the moment its PR merges. The banner shows **Live** (or **Reconnecting**), a toast announces each page that becomes Implemented, the list also refreshes every 30 s as a safety net, and an admin's open tab closes any feature whose pages are all Implemented automatically (same rule as `sync-features`). Nothing is ticked by the browser except that deterministic rule.

## Finish everything

Every page prompt, the Builder and the **Finisher** share one "complete means" bar (`COMPLETE_BAR` in `ship.ts`): all features working on the real API, DB + backend + frontend, four-layer validation, nothing hard-coded, tests with no skips, docs updated, unconfirmed rules built as configuration. After a page the AI takes the next free page. **The software is built when every page on Hub → Pages + prompts is Completed**; it is complete when the release gates below are also signed off. The **Finisher** prompt (Ship Marunthagam → Prompts, or the button on Pages + prompts) runs that loop across all pages in phase order.

## Status words and ticking (Pages + prompts)

Pages: **To build** (nobody started) → **Building** → **In review** (PR open) → **Implemented** (Completed); **Partial** stays open on purpose. Features: To build → Building → In review → QA → **Implemented** (Done). The merge ticks pages and cards automatically; a maintainer only fixes drift: **Accept page…** (after reviewing and merging the PR: BE + FE ready, cards Done, page Implemented, its features updated) and **Sync features** (moves every feature to Implemented whose pages are all Implemented). The AI never moves a card by hand. The banner turns green, "Software build complete", only when every page and every feature is Implemented; then the release gates decide when it is complete.

## The prompts

Copy them from **Hub → Ship Marunthagam → Prompts** (source: `project-management/src/lib/ship.ts`; the full wording is also in `docs/team/AGENT_PROMPTS.md`). They work unchanged in Claude Code, Codex, Cursor and Antigravity.

## Audit cadence

Run the **Auditor** prompt at the start of every phase and before every release. It writes `docs/planning/AUDIT_<date>.md` (promised vs built, gap, owner, size) and lists the pages to build next.

## Release readiness: when the software is really complete

The Hub at 100% means everything planned was built and merged. It does not prove the software works, is safe or can be run. Release only when every gate below is signed off by its owner (the same list is on **Hub → Ship Marunthagam**; source `RELEASE_GATES` in `project-management/src/lib/ship.ts`).

| # | Gate | Sign-off | Defined in |
|---|---|---|---|
| 1 | Real flows tested end to end: scenario tests tie out stock and money, golden vectors pass in Java and TS, Playwright green with no skips | QA | `docs/testing/TEST_STRATEGY.md` |
| 2 | Security and tenant isolation: cross-tenant test on every endpoint, RLS on every tenant table, scans clean, no secrets in git | Tech lead | `docs/security/SECURITY.md` |
| 3 | Compliance: every ⚠ rule confirmed or shipped OFF; researched answers signed off; no claim of direct GST filing | `@prakalya` | `docs/compliance/RULES_TO_CONFIRM.md` |
| 4 | Offline billing and sync: no duplicate or lost document after reconnect, printers and scanners work, auto-update tested | Desktop owner | `docs/architecture/OFFLINE_SYNC.md` |
| 5 | Data and no hard-coding: `check:hardcode` and `check:hygiene` green, a real pharmacy's data imports and reconciles, backup restore tested | Backend + QA | `docs/architecture/VALIDATION_AND_BUSINESS_RULES.md` |
| 6 | Deploy and operate: staging mirrors production, rollback works, monitoring and nightly stock reconciliation live, load tested | DevOps | `docs/deployment/AZURE_DEPLOYMENT.md` |
| 7 | Pilot: one real shop bills for a week, issues triaged, Hub gates P0 to P7 Done (the phone app, P8, has its own gate), release notes written | Nitheesh | `docs/planning/PHASES.md` |
