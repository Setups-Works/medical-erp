---
description: Do one Marunthagam Hub task that isn't a page (master, adapter, fix, decision, compliance confirmation) and keep its card updated
---

Same playbook as `.claude/skills/build-task/SKILL.md`:

1. `npm run agent-task -- show <n>` (from `project-management/`). A page card → use `.agent/workflows/build-page.md`. Unclear or missing rule → `comment <n> "@prakalya …"` and stop.
2. Classify: decision / research (doc or ADR) · foundation (schema + `api` facade + tests) · fix / chore (smallest change + failing-first test).
3. `npm run agent-task -- start <n>`; branch from the LATEST develop (`git fetch origin && git switch -c <branch> origin/develop`), `pnpm sync:develop` before the PR; read root `AGENTS.md` and the folder `AGENTS.md` files.
4. Build per root `AGENTS.md` §4–§7 (migrations, module `api`, tenant from token, cross-tenant tests, audit, no hard-coding, OpenAPI + api-client).
5. `check <n> <items>` as items really finish.
6. `./mvnw verify` · `pnpm typecheck && pnpm test && pnpm check:design`.
7. One PR into `develop`, no AI attribution; `review <n> "what · PR · verified · open"`.
8. Stop; Nitheesh merges.
