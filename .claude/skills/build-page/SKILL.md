---
name: build-page
description: Build a Marunthagam page end to end (every feature, validation, SQL if needed, backend, frontend, one PR) and hand it to review so the merge ticks the Hub. Use when the developer says "build / create / make the <X> page", names a route from docs/product/PAGES.md (e.g. /masters/items/[id]), pastes a page row from Marunthagam Hub → Pages (name, route, feature IDs like CAT-20, BE ready / FE ready / Start page), or asks to start a page from Hub → Pages.
---

# Build a page

Follow `docs/team/BUILD_A_PAGE.md` exactly. In short:

1. A pasted Hub row: take the **route** from it (e.g. `/masters/items/[id]`). From `project-management/`: `npm run agent-task -- start-page "<route>"`. Taken by someone else → tell the developer who has it and suggest `next`. `.env.local` / `HUB_AGENT_AS` missing → stop and tell the developer.
2. Read every file under **READ BEFORE CODING** in the brief, the folder `AGENTS.md` of every folder you will touch, and the code under **WHAT EXISTS**.
3. Always start from the LATEST develop (never a stale local copy): `git fetch origin && git switch -c feature/<BE#>-<page-name> origin/develop`. Take your SQL migration timestamp only after this, later than every file already in `db/migration/`.
4. Build **everything on the brief's DONE WHEN list**: every feature on the page; every field rule in Zod + Bean Validation + service + DB constraint; SQL (only if the data model changes) → backend (module rules, audit, cross-tenant integration test, OpenAPI + `packages/api-client` regenerated) → frontend (`apps/web`, `packages/ui`, TanStack Query, real API, keyboard, 1280 / 375, Light / Dark) → docs. Use the backend-engineer / frontend-engineer sub-agents for their halves if helpful.
5. **Pull the latest develop again first: `pnpm sync:develop`** (do it before the first push, before the PR, and whenever another PR merged). Resolve conflicts per `docs/team/CONFLICT_FREE_COLLABORATION.md` §5; never commit conflict markers. Then `./mvnw verify` and `pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:hygiene && pnpm check:api && pnpm check:nav` must pass.
6. Commit (Conventional Commits), push, open **one PR into `develop`** titled with the Hub page name, layers and features (`feat(<area>): <Page name> page · BE #<n> FE #<n> · DB | no DB · <FEATURE-IDs>`, the exact line `start-page` / `finish-page` print), containing `Hub tasks: #<BE#> #<FE#>` and the DONE WHEN list ticked. **No AI attribution.**
7. `npm run agent-task -- finish-page "<route>" "what changed · PR link · how verified"` (add `--partial` if a later-phase feature on the page is not built). Then stop.

Don't tick BE ready / FE ready / features or move cards to Done yourself: Nitheesh's merge does it through CI (`hub-on-merge.yml`).

Never end by asking the developer what to do next. If the page or feature turns out to be merged already, audit it against DONE WHEN and build what is left (including the page's other open features); if nothing is left, `comment` the evidence for @nitheesh and report the result. Missing business / tax / legal rule: do not stop. Check `docs/compliance/RESEARCHED_ANSWERS.md`, else search the web (official sources first, generic queries only), record the answer there with source URL, date and confidence A / B / C, build it as configuration (confidence C or conflicting sources: OFF by default behind a tenant setting), and `comment` it for @prakalya to sign off. The ⚠ stays until the expert confirms. Never invent a rule without a source.
