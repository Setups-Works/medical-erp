---
name: audit-software
description: Compare what Marunthagam promises with what is built and write the gap list, without changing code. Use when asked to "audit the software", "what is really done", "promised vs built", "check the Completed pages are real", or at the start of a phase or before a release.
---

# Audit the software

Read-only. Sources: `docs/product/FEATURES.md` and `PAGES.md` (promised), the Hub (built on the board), the code on `develop` (actually built), `docs/planning/CURRENT_STATE.md`.

1. `npm run agent-task -- phase <Pn>` for every phase P0 to P7: pages, features, board counts, and every page whose cards are Done but which is not ticked.
2. Spot-check each Completed page really exists: route in `apps/web`, endpoints in `backend/marunthagam-api`, Flyway migration, cross-tenant test, Playwright spec. List any ticked page missing a layer.
3. Run `pnpm check:hardcode` and `pnpm check:hygiene`; list every hard-coded business value.
4. Write `docs/planning/AUDIT_<yyyy-mm-dd>.md`: a table (area, promised, built, gap, owner, size) and the ordered list of pages to build next. Comment the summary on the phase gate card.

Report facts only; mark anything you could not verify as unverified.

Rules that stay the same: no AI attribution, never commit to `main` or `develop` directly, never merge into `main`, never move a card to Done or tick a page by hand (the merge does), never invent a business or tax rule without a source.
