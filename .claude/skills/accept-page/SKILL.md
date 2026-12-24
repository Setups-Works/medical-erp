---
name: accept-page
description: Verify a Marunthagam page is really fully built (evidence per feature) and accept it in the Hub, or list what is missing. Use when asked to "accept the <X> page", "accept with AI", "is this page really done", or when the page prompt on Hub → Pages + prompts finds the page already built and merged.
---

# Accept a page

Accept only a page that is REALLY fully built. Never mark a partial slice complete to turn numbers green.

1. `cd project-management && npm run agent-task -- page "<route>"` and `show <BE card#>`: PR link, merged, partial or not. `HUB_AGENT_AS` missing → stop and say so.
2. Gather evidence per feature on the page (read-only): the screen exists in `apps/web` and works against the real API; endpoints in `backend/marunthagam-api` and the Flyway migration exist; a cross-tenant test and a Playwright spec exist; no stub, TODO or mock-only code; `pnpm check:hardcode` clean for the touched files; the merged PR's DONE WHEN list fully ticked and nothing marked "not built".
3. Everything true and the PR is not `--partial` → `npm run agent-task -- complete-page "<route>"`, then `npm run agent-task -- sync-features`. `complete-page` only works when `HUB_AGENT_AS` is Nitheesh or Meyyarivu; for anyone else stop after step 2 and comment on the BE card with the evidence and `@nitheesh this can be accepted`.
4. Anything missing, partial or unverifiable → do not accept, and **do not stop at a report**: build every missing part that can be built now (`ship-page`). A missing part that needs an unbuilt page, module or feature (find it with `npm run agent-task -- feature <ID>`) means take that prerequisite page first, then return. Only a rule awaiting `@prakalya` sign-off is a legitimate wait: ship it as configuration, OFF by default. Leave the result on the BE card with `npm run agent-task -- comment <card#> "..."` (works on any card); if that fails, print the exact text.
   The same applies when the Hub already shows the page Completed but a feature is not Done or an action on the screen is disabled or missing: the tick is not proof, so build the gap (prerequisites first), never answer with an audit alone.
5. Report: page, evidence per feature, accepted or not, why. No questions.

Rules that stay the same: no AI attribution, never move a card to Done by hand, never invent a rule without a source.
