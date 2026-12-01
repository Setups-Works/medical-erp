---
description: Build a MENO page end to end (every feature, validation, SQL if needed, backend, frontend, one PR) when asked to "build / create / make the <X> page" or given a pasted Hub → Pages row
---

Follow `docs/team/BUILD_A_PAGE.md` step by step (it is the same playbook for every AI agent):

1. In `project-management/` run `npm run agent-task -- start-page "<route>"` (from a pasted Hub row, use its route) and keep the printed brief. A taken page → tell the developer who holds it.
2. Read every doc listed under READ BEFORE CODING, the root `AGENTS.md`, and the `AGENTS.md` of every folder you touch.
3. Branch `feature/<BE#>-<page-name>` from `develop`.
4. Build everything on the brief's DONE WHEN list: every feature, validation in Zod + Bean Validation + service + DB, SQL (if needed) → backend → frontend wired to the real API → docs.
5. Run `./mvnw verify` and `pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:api && pnpm check:nav`.
6. One PR into `develop` with `Hub tasks: #<BE#> #<FE#>` and the DONE WHEN list ticked, no AI attribution.
7. `npm run agent-task -- finish-page "<route>" "…PR link…"` (`--partial` if a later-phase feature is left), then stop. The merge ticks the page, its features and the cards.
