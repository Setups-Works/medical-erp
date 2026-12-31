# Page runbook: copy the prompt, the AI finishes the page

The one document an AI follows from the moment a developer pastes a page prompt (Hub → **Pages + prompts** → *Copy prompt*) until the page shows **Implemented** on that same screen. It adds no new rules: it puts the existing ones in order. Deeper detail: [BUILD_A_PAGE.md](BUILD_A_PAGE.md) (build), [SHIP_MENO.md](SHIP_MENO.md) (plan, self-merge gate, release gates), `AGENTS.md` (architecture rules).

## What the developer does

1. Hub → Pages + prompts → find the page → **Copy prompt**.
2. Paste it into Claude Code, Codex, Cursor or Antigravity, in the repo, signed in as themself (`project-management/.env.local` has `HUB_AGENT_AS`).
3. Walk away. Come back to a merged PR and a page marked **Implemented**.

## What the AI does (in this order, never skipping a step)

| # | Step | Command / action | Done when |
|---|---|---|---|
| 0 | **Identity** | `HUB_AGENT_AS` is set in `project-management/.env.local`. Missing: stop and say so (never invent one). | You act as that developer. |
| 1 | **Take the page** | `cd project-management && npm run agent-task -- start-page "<route>"` | BE and FE cards In progress; the brief (DONE WHEN, docs, PR title) is printed. A page someone else holds: stop and name them. |
| 2 | **Read** | Every doc the brief lists, the FEATURES.md row of each feature, the `AGENTS.md` of every folder you touch. | Nothing in the brief is unread. |
| 3 | **Branch** | `git fetch origin && git switch -c feature/<BE#>-<page-name> origin/develop` | Branch from fresh `develop`. |
| 4 | **Audit** | What already exists for this page on `develop` (code, migrations, tests, merged PRs)? | A written gap list per feature. Build only the gap. |
| 5 | **Database** | New Flyway file `V<yyyyMMddHHmm>__<what>.sql` (never edit an applied one): `tenant_id`, RLS, index starting with `tenant_id`, audit columns, `version`; `docs/database/DATA_MODEL.md` updated. | Migration applies on a clean database. |
| 6 | **Backend** | Module `api/web/service/domain/repository`, Bean Validation, audit, idempotency for money or stock, cross-tenant test per endpoint; regenerate OpenAPI and `packages/api-client`. | `./mvnw verify` green. |
| 7 | **Frontend** | The real screen in `apps/web` from `packages/ui`; TanStack Query hooks; Zod forms; tokens only; keyboard operable; 1280 and 375 wide; light and dark; real API, no mock. | Every feature usable in the browser. |
| 8 | **Tests** | Unit test per business rule, integration test per endpoint, Playwright spec per page. Nothing skipped or disabled. | All green locally. |
| 9 | **Verify** | `pnpm sync:develop`; `(cd backend/marunthagam-api && ./mvnw verify)`; `pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:hygiene && pnpm check:api && pnpm check:nav` | Zero failures. |
| 10 | **Self-review** | Diff against `AGENTS.md` §4: module boundaries, tenant isolation, ledger stock, exact money, immutable posted documents, audit, four-layer validation, **nothing hard-coded**, docs updated. Tick DONE WHEN honestly. | Anything unbuilt is written as "not built". |
| 11 | **Open the PR** | One PR into `develop`, titled as the brief printed, with the line `Hub tasks: #<BE#> #<FE#>`, DONE WHEN ticked, test evidence, screenshots (light and dark). No AI attribution. | PR link exists. |
| 12 | **Hand over to the Hub** | `npm run agent-task -- finish-page "<route>" "what changed · PR link · how verified"` (do not add `--partial`: finish every feature of the page in this run, building any prerequisite page, module or feature it needs first; `--partial` only for something blocked outside the repo, named in the summary). **Run this before merging**: the merge workflow only touches cards that are In review. | Both cards In review; page shows *In review* on Pages + prompts. |
| 13 | **Wait for green** | `gh pr checks <n>`; start the next page while CI runs (step 1 again). Red check: fix it on the branch first. | Every check green, branch up to date with `develop`. |
| 14 | **Merge** | `gh pr merge <n> --merge` (self-merge gate: never `--admin`, never a red or pending check, never into `main`). | PR merged into `develop`. |
| 15 | **Confirm in the Hub** | After the *Hub on merge* workflow (about a minute): `npm run agent-task -- page "<route>"`. A full page shows Completed and its features Done; a `--partial` page keeps the page open on purpose. | The page reads **Implemented** on Hub → Pages + prompts. If it does not after ~10 minutes: comment on the BE card with the PR link and what you see; do **not** tick anything by hand. |
| 16 | **Next** | `npm run agent-task -- next`, take the next free page, repeat from step 1, until none is left. Then the open board cards (`build-task` playbook). | Hub → Pages + prompts banner: pages, features and board all Implemented. |

## When something is missing or wrong

- **A business, tax or legal rule is missing or unconfirmed:** do not ask. Check `docs/compliance/RESEARCHED_ANSWERS.md`, then search the web (official sources first: GST portal / CBIC, CDSCO and state drug control, gazette, Income Tax; generic queries only, never project or patient data). Record the answer there with URL, date and confidence (A / B / C). Build it as configuration (effective-dated table or tenant setting); confidence C ships OFF. Comment on the Hub card for `@prakalya`. The PR says "researched, awaiting sign-off".
- **CI fails on a PR you already opened:** fix it on that branch before taking new work.
- **The merge is refused** (branch protection, required review, conflict): fix the cause or comment on the card for a maintainer. Never bypass it.
- **A dependency page is not merged yet:** skip to the next free page and return later.
- **Everything on the page is already built:** comment on the card with the evidence (PR links, tests) and `@nitheesh this can be accepted`; do not rebuild.

## Complete means (all true before step 11)

- Every feature on the page works end to end against the real API: create, read, update, list, search, validation errors, empty / loading / error states, permissions per role, audit trail. No stubs, TODOs, placeholder data or mock-only code.
- Database, backend and frontend all exist for it.
- Nothing hard-coded: tax rates, units, schedules, states, limits, option lists come from configuration or the API; permissions are checked, never role names.
- Money exact (`BigDecimal` / `decimal.js`), stock ledger-based, posted documents immutable; counter billing works offline with client UUIDs and idempotency keys.
- Docs updated: folder `AGENTS.md`, `CURRENT_STATE.md`, `DATA_MODEL.md`, OpenAPI + api-client.

## Never

Commit to `main` or `develop` directly · merge into `main` · merge with a red or pending check or `--admin` · move a card to Done by hand · tick BE / FE ready or a feature by hand · edit an applied migration or the test vectors · invent a rule without a source · add AI attribution · put real customer or patient data anywhere.

## How the Hub shows it

Hub → **Pages + prompts**: *To build* → *Building* (step 1) → *In review* (step 12) → **Implemented** (step 15). The banner turns green, "Software build complete", when every page, feature and board card is Implemented. The release gates on Ship Marunthagam then decide when the software is complete.
