---
name: ship-page
description: Take ONE Marunthagam page from nothing to merged and Implemented: database, backend, frontend, tests, PR, finish-page, wait for green, merge, confirm in the Hub. Use when a developer pastes a prompt from Hub → Pages + prompts, or says "ship the <X> page", "complete <route> and merge it", "finish this page fully". build-page stops at the PR; this one goes through the merge.
---

# Ship a page

Follow `docs/team/PAGE_RUNBOOK.md` exactly (16 steps). The short form:

1. `HUB_AGENT_AS` is set in `project-management/.env.local` (missing → stop and tell the developer; never invent one).
2. `cd project-management && npm run agent-task -- start-page "<route>"` and read every doc it lists plus the `AGENTS.md` of each folder you touch.
3. Branch `feature/<BE#>-<page-name>` from fresh `origin/develop`.
4. Audit what already exists, then build only the gap for **every** feature on the page: database (new Flyway file, RLS) → backend (module, validation, audit, cross-tenant tests, OpenAPI + api-client) → frontend (real API, tokens, keyboard, 1280/375, light/dark) → tests (unit, integration, Playwright, none skipped) → docs.
5. Verify, then run the `self-review` skill on your diff.
6. One PR into `develop` with `Hub tasks: #<BE#> #<FE#>`; then `npm run agent-task -- finish-page "<route>" "…"` **before** merging (the merge workflow only ticks cards that are In review).
7. Start the next page while CI runs; when every check is green, run the `self-merge` skill.
8. About a minute after the merge: `npm run agent-task -- page "<route>"` must show Completed (a `--partial` page stays open on purpose). Not after ~10 minutes → comment on the BE card with the PR link; never tick by hand.

Complete means every feature works on the real API, nothing hard-coded, no stubs or skipped tests. A missing rule → the `research-rule` skill, never a question or a guess.

Rules that stay the same: no AI attribution, never commit to `main` or `develop` directly, never merge into `main`, never move a card to Done or tick a page by hand (the merge does), never invent a business or tax rule without a source.
