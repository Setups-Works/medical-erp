---
name: build-task
description: Do one Marunthagam Hub task that isn't a page (a shared master or schema, an adapter, a fix, a decision record, a compliance confirmation) end to end, keeping its Hub card updated. Use when the developer says "build / do / work on task 1050", "#1050", or picks a non-page task from build-next. For a page from docs/product/PAGES.md use build-page instead.
---

# Build a task

Playbook: `docs/team/AGENT_TASK_WORKFLOW.md` (commands) and `docs/team/BUILD_A_PAGE.md` § "Pick by board" (foundations). Run Hub commands from `project-management/`.

1. **Read it.** `npm run agent-task -- show <n>`. If it is a page card (title starts "Backend ·" / "Frontend ·"), switch to the `build-page` skill. If the task is unclear or needs a business / tax / pharmacy rule that isn't in `docs/`: `npm run agent-task -- comment <n> "@prakalya …"` (or the owner) and stop. Never invent rules.
2. **Classify it** from the description and labels:
   - *decision / research* (ADR, provider choice, "Confirm compliance rule") → produce the doc (ADR in `docs/decisions/`, an entry in `docs/compliance/`); no code unless the task says so.
   - *foundation* (a master, a shared table, an adapter several pages use) → schema + `api` facade + tests; no screen unless the task says so.
   - *fix / chore* → the smallest change that fixes it, with a test that failed before.
3. **Start it.** `npm run agent-task -- start <n>`. Branch from the LATEST develop (`git fetch origin && git switch -c feature/<n>-short-name origin/develop`, or `bugfix/…`/`chore/…`); run `pnpm sync:develop` before the PR and whenever another PR merges. Name: `feature/<n>-short-name` (or `bugfix/…`, `chore/…`). Read the root `AGENTS.md` and the `AGENTS.md` of every folder you will touch.
4. **Build** following the repo rules (root `AGENTS.md` §4–§7): new Flyway file + `DATA_MODEL.md` for schema, module boundaries through `api`, tenant from the token, cross-tenant test for any endpoint, audit every write, no hard-coded business values, OpenAPI + `packages/api-client` regenerated when the API changes.
5. **Tick as items really finish:** `npm run agent-task -- check <n> <items>`. Comment at the plan, a blocker and the PR.
6. **Verify:** `./mvnw verify` (backend), `pnpm typecheck && pnpm test && pnpm check:design` (frontend), docs render for doc-only tasks.
7. **One PR into `develop`** (template, the task number, no AI attribution), then `npm run agent-task -- review <n> "what changed · PR link · how verified · open points"`.
8. **Stop.** Nitheesh reviews and merges. Pages that were waiting on this foundation can start now; say which (`npm run agent-task -- next`).
