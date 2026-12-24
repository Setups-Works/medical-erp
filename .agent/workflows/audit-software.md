---
description: Compare what Marunthagam promises with what is built and write the gap list, without changing code
---

Same playbook as `.claude/skills/audit-software/SKILL.md` (every AI agent follows the same steps):

Read-only. Sources: `docs/product/FEATURES.md` and `PAGES.md` (promised), the Hub (built on the board), the code on `develop` (actually built), `docs/planning/CURRENT_STATE.md`.

1. `npm run agent-task -- phase <Pn>` for every phase P0 to P7: pages, features, board counts, and every page whose cards are Done but which is not ticked.
2. Spot-check each Completed page really exists: route in `apps/web`, endpoints in `backend/marunthagam-api`, Flyway migration, cross-tenant test, Playwright spec. List any ticked page missing a layer.
3. Run `pnpm check:hardcode` and `pnpm check:hygiene`; list every hard-coded business value.
4. Write `docs/planning/AUDIT_<yyyy-mm-dd>.md`: a table (area, promised, built, gap, owner, size) and the ordered list of pages to build next. Comment the summary on the phase gate card.

Report facts only; mark anything you could not verify as unverified.

Never commit to `main` or `develop` directly, never merge into `main`, never move a card to Done by hand, no AI attribution, never invent a rule without a source.
