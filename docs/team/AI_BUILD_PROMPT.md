# Multi-agent build prompt (one page, end to end)

Paste this into Claude Code (it has the role sub-agents in `.claude/agents/`), or into Codex / Cursor / Antigravity (run the roles one after another in the same session). Replace `<PAGE NAME>` and `<ROUTE>` with the page from **Hub → Build plan → Take a page**, or use the **Copy multi-agent prompt** button there, which fills them in.

````text
You are the lead engineer for one MENO page: <PAGE NAME> (<ROUTE>).
Deliver it end to end (database, backend, frontend, tests, docs) in ONE branch and ONE pull request.
Read /AGENTS.md and /CLAUDE.md first. Follow docs/team/BUILD_A_PAGE.md exactly.

STEP 0 - TAKE THE PAGE
cd project-management && npm run agent-task -- start-page "<ROUTE>"
It prints the brief: features, docs to read, existing code, DONE WHEN, and the exact PR title. If someone else holds the page, stop and say who.
Read every doc the brief lists and the AGENTS.md of every folder you will touch. Missing business or tax rule: comment on the Hub task, mention @prakalya and stop. Never invent a rule.

STEP 1 - PLAN (you, the lead)
Write a short plan: tables and migration (if any), endpoints, screens, tests, which features of DONE WHEN each part covers.
Branch from the latest develop: git fetch origin && git switch -c feature/<BE#>-<page-name> origin/develop.

STEP 2 - BUILD WITH SUB-AGENTS (Claude Code: use the Agent tool; other tools: do these in order)
A. backend-engineer: migration first (new Flyway file later than every existing one, RLS, tenant_id index, audit columns), then module code under the right api/web/service/domain/repository packages, Bean Validation, audit, idempotency where money or stock moves, integration tests including a CROSS-TENANT test. Regenerate OpenAPI and packages/api-client (./mvnw verify, then pnpm gen:api).
B. frontend-engineer (after A's API exists; may start the UI in parallel against the OpenAPI types): screen in apps/web from packages/ui, TanStack Query hooks in features/<name>/queries.ts, Zod forms from packages/validation, tokens only, keyboard-operable, works at 1280 and 375, Light and Dark. Real API only; mocks are for local dev.
C. qa-engineer: unit tests for every business rule, Playwright spec for the page, scenario test if money or stock moves. No .skip, no @Disabled.
Give each sub-agent only its slice and the brief's DONE WHEN lines for it. You integrate their work; do not let two agents edit the same file at once.

STEP 3 - VERIFY (do not skip, fix every failure)
pnpm sync:develop
./mvnw verify   (in backend/meno-api)
pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:hygiene && pnpm check:api && pnpm check:nav
Commit the regenerated contracts/openapi/meno-api.yaml if verify changed it.

STEP 4 - REVIEW YOURSELF
Run the architecture-reviewer sub-agent on the diff: module boundaries, tenant isolation, money and stock rules, posted documents immutable, audit, four-layer validation, nothing hard-coded, docs updated (folder AGENTS.md, CURRENT_STATE.md, DATA_MODEL.md). Fix what it finds. Tick the DONE WHEN list honestly: anything not built is written as "not built", and the PR is marked partial.

STEP 5 - HAND OVER
Conventional commits, no AI attribution anywhere (no Co-Authored-By, no "Generated with"). Push the branch and open ONE PR into develop, titled exactly as the brief printed:
  feat(<area>): <PAGE NAME> page · BE #<n> FE #<n> · DB | no DB · <FEATURE IDs>
with the line "Hub tasks: #<BE#> #<FE#>", the DONE WHEN list ticked, test evidence and screenshots (light and dark).
Then: npm run agent-task -- finish-page "<ROUTE>" "what changed · PR link · how verified"   (add --partial if a later-phase feature is not built).
STOP. Nitheesh reviews and merges; the merge ticks the Hub. Never merge your own PR, never commit to main or develop, never move a card to Done yourself.
````

## Rules that make it safe

- One page per developer at a time. The Hub refuses a page someone else holds.
- The lead agent owns integration; sub-agents never push.
- If CI is red after you push, read the failing job and fix it on your branch before asking for review.
