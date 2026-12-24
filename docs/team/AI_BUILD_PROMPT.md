# AI build prompt (any tool: Claude Code, Codex, Antigravity, Cursor)

Developers use different AI tools. The **same prompt works in all of them**: it relies only on files in this repo, never on a tool-specific feature. Pick a free page on **Hub → Build plan → Take a page** and press **Copy AI prompt** (it fills in the page name and route), or copy the text below.

| Tool | How it finds the rules | Notes |
|---|---|---|
| Claude Code | `CLAUDE.md` → `AGENTS.md`, skills in `.claude/skills` (`build-page`, `build-next`, `close-phase`) | Can also say just "build the <page> page" |
| Codex | `AGENTS.md` (root and every folder) | Paste the prompt; it reads the playbooks named in it |
| Antigravity | `.agent/workflows/*.md` (`build-page`, `build-next`, `close-phase`) | "build the <page> page" or paste the prompt |
| Cursor and others | `AGENTS.md` | Paste the prompt |

Everything the tools need is in the repo: `AGENTS.md`, `docs/team/BUILD_A_PAGE.md`, the folder `AGENTS.md` files, and the Hub CLI `npm run agent-task`. If the tool supports sub-agents or parallel tasks, it may use them for the backend and frontend halves; if not, it does them in order. The result is the same.

````text
You are building one Marunthagam page: <PAGE NAME> (<ROUTE>).
Deliver it end to end (database, backend, frontend, tests, docs) in ONE branch and ONE pull request.
Read AGENTS.md first, then follow docs/team/BUILD_A_PAGE.md exactly. Do not ask me for more instructions.

1. TAKE THE PAGE
   cd project-management && npm run agent-task -- start-page "<ROUTE>"
   It prints the brief: features, docs to read, existing code, DONE WHEN, and the exact PR title. If someone else holds the page, stop and tell me who.
   Read every doc the brief lists and the AGENTS.md of every folder you will touch.
   If a business or tax rule is missing: comment on the Hub task, mention @prakalya, and stop. Never invent a rule.

2. BRANCH
   git fetch origin && git switch -c feature/<BE#>-<page-name> origin/develop

3. BUILD, in this order (do not skip a layer)
   a. Database: a NEW Flyway file V<yyyyMMddHHmm>__<what>.sql later than every existing one (never edit an applied one); tenant_id, RLS, indexes, audit columns; update docs/database/DATA_MODEL.md.
   b. Backend: Spring module (api/web/service/domain/repository), Bean Validation, audit, idempotency if money or stock moves, integration tests including a CROSS-TENANT test. Regenerate OpenAPI and packages/api-client.
   c. Frontend: apps/web screen from packages/ui, TanStack Query hooks in features/<name>/queries.ts, Zod forms, tokens only, keyboard-operable, 1280 and 375 wide, Light and Dark, real API.
   d. Tests: unit tests for every business rule, a Playwright spec for the page. Never skip or disable a test.
   e. Docs: folder AGENTS.md, docs/planning/CURRENT_STATE.md.

4. VERIFY (fix every failure)
   pnpm sync:develop
   (cd backend/marunthagam-api && ./mvnw verify)
   pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:hygiene && pnpm check:api && pnpm check:nav
   Commit contracts/openapi/marunthagam-api.yaml if verify regenerated it.

5. REVIEW YOURSELF
   Check your diff against AGENTS.md section 4: module boundaries, tenant isolation, money and stock rules, posted documents immutable, audit, four-layer validation, nothing hard-coded, docs updated. Fix what you find. Tick DONE WHEN honestly: anything not built is written as "not built" and the PR is partial.

6. HAND OVER
   Conventional commits. NO AI attribution anywhere (no Co-Authored-By, no "Generated with").
   Push the branch and open ONE PR into develop, titled exactly as the brief printed:
     feat(<area>): <PAGE NAME> page · BE #<n> FE #<n> · DB | no DB · <FEATURE IDs>
   with the line "Hub tasks: #<BE#> #<FE#>", the DONE WHEN list ticked, test evidence, screenshots (light and dark).
   Then: npm run agent-task -- finish-page "<ROUTE>" "what changed · PR link · how verified"   (add --partial if a later-phase feature is not built).
   When every CI check is green, merge your own PR into develop (gh pr merge <n> --merge; never --admin, never a red or pending check, never into main); the merge ticks the Hub. Never commit to main or develop directly, never move a card to Done yourself.
````

Whole-software view, all four role prompts (builder, merger, closer, auditor) and the after-PR checklist: [SHIP_MENO.md](SHIP_MENO.md) · [AGENT_PROMPTS.md](AGENT_PROMPTS.md) · Hub → Ship Marunthagam.

## No questions: the AI decides

The prompts copied from the Hub end with an **AUTONOMY** block. The developer pastes the prompt and walks away, so the AI must never finish with "what should I do next?". It audits what already exists on `develop`, builds only the gap, builds the page's other open features if the feature itself is already merged, and, if truly nothing is missing, comments on the Hub card for Nitheesh with the evidence. It does not stop for a missing or unconfirmed business, tax or legal rule either: it checks `docs/compliance/RESEARCHED_ANSWERS.md`, then **searches the web itself** (official sources first, generic queries only, never project or patient details), records the answer there with source URL, date and confidence (A / B / C), builds it as **configuration** (never a constant in code; confidence C or conflicting sources ship OFF by default behind a tenant setting), and comments on the card for `@prakalya` so they can sign off later. The PR says "researched, awaiting sign-off". The ⚠ stays on the source row until the named expert confirms.

## Rules that make it safe in every tool

- One page per developer at a time; the Hub refuses a page someone else holds.
- Never push to `main` or `develop`; merge your own PR into `develop` only once all CI checks are green (self-merge gate in SHIP_MENO.md), never into `main`.
- If CI is red after you push, read the failing job and fix it on your branch before asking for review.
- Your Hub identity comes from `project-management/.env.local` (`HUB_AGENT_AS`); if it is missing, ask Nitheesh, do not invent one.

## One feature or one card at a time

Not every developer builds a whole page. On **Hub → Build plan**, each row under **Open features** and **Open board cards** has a copy icon. It copies a prompt for that one item:

- **Feature (e.g. CAT-01):** the AI must change the **existing page** that lists the feature (the route is named in the prompt), take that page with `start-page`, build only that feature's slice (database, backend, frontend, tests, docs), and finish with `finish-page --partial` while other features remain on the page. It must not create a new page. A feature no page lists is sent to `agent-task feature <ID>` first, so nobody invents a screen.
- **Board card (foundation, decision, QA, compliance):** follows the `build-task` playbook for that card number.

Both prompts end with the same rules: nothing hard-coded (values come from configuration tables, tenant settings or the API; permissions, never role names), money exact, validation in four layers, tenant isolation, reuse existing code, stop and ask `@prakalya` for any missing rule.
