---
description: Build a Marunthagam page end to end (every feature, validation, SQL if needed, backend, frontend, one PR) when asked to "build / create / make the <X> page" or given a pasted Hub → Pages row
---

Follow `docs/team/BUILD_A_PAGE.md` step by step (it is the same playbook for every AI agent):

1. (Never end with a question: if the page is already merged, audit it against DONE WHEN, build what is left, or comment the evidence for @nitheesh.) In `project-management/` run `npm run agent-task -- start-page "<route>"` (from a pasted Hub row, use its route) and keep the printed brief. A taken page → tell the developer who holds it.
2. Read every doc listed under READ BEFORE CODING, the root `AGENTS.md`, and the `AGENTS.md` of every folder you touch.
3. Branch from the LATEST develop: `git fetch origin && git switch -c feature/<BE#>-<page-name> origin/develop`. Pick any new migration timestamp only after this.
4. Build everything on the brief's DONE WHEN list: every feature, validation in Zod + Bean Validation + service + DB, SQL (if needed) → backend → frontend wired to the real API → docs.
5. Pull the latest develop again: `pnpm sync:develop` (before the first push, before the PR, whenever another PR merges); resolve conflicts per `docs/team/CONFLICT_FREE_COLLABORATION.md` §5, never commit conflict markers. Then run `./mvnw verify` and `pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:hygiene && pnpm check:api && pnpm check:nav`.
6. One PR into `develop` titled `feat(<area>): <Page name> page · BE #<n> FE #<n> · DB | no DB · <FEATURE-IDs>` (copy the line `finish-page` prints), with `Hub tasks: #<BE#> #<FE#>` and the DONE WHEN list ticked, no AI attribution.
7. `npm run agent-task -- finish-page "<route>" "…PR link…"` (`--partial` if a later-phase feature is left), then stop. The merge ticks the page, its features and the cards.
