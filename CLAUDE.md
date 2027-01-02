@AGENTS.md

# Claude Code specifics

- Prefer Read/Edit/Write over shell heredocs when changing project files.
- "Build / create the <X> page" → use the `build-page` skill (`.claude/skills/build-page`, playbook `docs/team/BUILD_A_PAGE.md`).
- "Close out P1" / "what is left in P4" / "pages are done but features or the board are pending" → `close-phase` skill (`docs/team/PHASE_CLOSEOUT.md`, Hub → Build plan).
- Nitheesh: "review the PRs" / "merge all PRs" / "accept this page" → `review-merge` skill.
- A `mobile:/` route, "do MF-03" or "build the mobile app" → `build-mobile-screen` skill (plan in `docs/mobile/`).
- Full catalogue of skills and trigger phrases: `docs/team/SKILLS.md`. "Ship the <X> page" / pasted Hub prompt → `ship-page` (through merge); "finish the software" → `ship-all`; "review my changes" → `self-review`; "merge my PR" → `self-merge`; "CI failed" → `fix-ci`; missing rule → `research-rule`; "audit the software" → `audit-software`; "ready to release?" → `release-readiness`.
- "What should I build next?" → `build-next` skill; "do task 1050" (not a page) → `build-task` skill.
- Role sub-agents live in `.claude/agents/` (backend-engineer, frontend-engineer, qa-engineer, devops-engineer, business-analyst, architecture-reviewer). Use the one that matches the folder you are changing.
- Before finishing a task: backend `./mvnw verify`, frontend `pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode`.
- Don't commit or push unless asked. Branch from `develop`, never commit `.env*`, use Conventional Commits.
- **Never add AI attribution**: no `Co-Authored-By: Claude` lines in commits and no "Generated with Claude Code" footer in PRs.
- Given a Hub task number, keep its card updated with `npm run agent-task` (AGENTS.md §8, "Keep Marunthagam Hub updated").- Ask before destructive actions (dropping data, editing applied migrations, rotating keys, touching Azure).
- The project is in the FOUNDATION phase: if the issue doesn't say "implement", produce docs/plans, not code.
