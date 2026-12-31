---
description: Verify a Marunthagam page is really fully built (evidence per feature) and accept it in the Hub, or list what is missing
---

Same playbook as `.claude/skills/accept-page/SKILL.md`:

Accept only a page that is REALLY fully built. Never mark a partial slice complete to turn numbers green.

1. `cd project-management && npm run agent-task -- page "<route>"` and `show <BE card#>`: PR link, merged, partial or not. `HUB_AGENT_AS` missing → stop and say so.
2. Gather evidence per feature on the page (read-only): the screen exists in `apps/web` and works against the real API; endpoints in `backend/marunthagam-api` and the Flyway migration exist; a cross-tenant test and a Playwright spec exist; no stub, TODO or mock-only code; `pnpm check:hardcode` clean for the touched files; the merged PR's DONE WHEN list fully ticked and nothing marked "not built".
3. Everything true and the PR is not `--partial` → `npm run agent-task -- complete-page "<route>"`, then `npm run agent-task -- sync-features`. `complete-page` only works when `HUB_AGENT_AS` is Nitheesh or Meyyarivu; for anyone else stop after step 2 and comment on the BE card with the evidence and `@nitheesh this can be accepted`.
4. Anything missing, partial or unverifiable → do not accept, and do not stop at a report: build every missing part that can be built now (`ship-page`); a missing part that needs an unbuilt page, module or feature means take that prerequisite page first, then return. Only a rule awaiting `@prakalya` sign-off is a legitimate wait (ship it as configuration, OFF by default). Leave the result on the BE card with `npm run agent-task -- comment <card#> "..."` (works on any card); if that fails, print the exact text.
5. Report: page, evidence per feature, accepted or not, why. No questions.
