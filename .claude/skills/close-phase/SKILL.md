---
name: close-phase
description: Take a Marunthagam phase from "pages built" to fully finished: pages Completed, features Done, board cards Done, nothing stuck between them. Use when the developer or Nitheesh asks "close out P1", "what is left in P4", "why are features still open", "finish the phase", "the pages are done but the board / features are pending", or types /close-phase. Read-only diagnosis first, then fixes one page at a time with build-page / build-task.
---

# Close a phase

A phase is finished only when its **three tracks agree**: every page Completed, every feature card Done, every other board card Done. Playbook: `docs/team/PHASE_CLOSEOUT.md`. The Hub shows the same thing live at **Build plan** (`/build`).

1. From `project-management/`: `npm run agent-task -- phase <Pn>` (no `Pn` = the current phase). `.env.local` / `HUB_AGENT_AS` missing → stop and tell the developer.
2. Read the report and sort what is left into five buckets:
   - **Open pages, not started** → `build-page` skill, one page per developer, phase order (`next` shows who is free).
   - **Open pages, started** → finish them (`build-page`), or tell their owner.
   - **NEEDS ATTENTION: cards Done, page not ticked** → check the merged PR's "DONE WHEN". Fully built → `npm run agent-task -- complete-page "<route>"` (Nitheesh only). Partial slice (PR says `--partial`, or lists "not built") → leave open and list what is missing; that missing part is the next piece of work.
   - **Features open though all their pages are Completed** → `npm run agent-task -- sync-features` (Nitheesh only; safe to repeat).
   - **Features with no page / other board cards** → `build-task` skill, or `comment` the owner. A feature with an unconfirmed ⚠ rule waits for `@prakalya`: never build or tick it on a guess.
3. Do the smallest fix first (ticks and syncs cost nothing), then build. After each page or task, re-run `phase <Pn>` and show the developer the new counts.
4. Stop when the three tracks are full, and say so ("P1: pages 12/12, features 31/31, board 9/9: gate open"). If something is blocked, name it and who unblocks it. Never mark a partial page complete to make the numbers green.

Rules that stay the same: never move a card to Done yourself (the merge does; `complete-page` and `sync-features` are Nitheesh's by hand), no AI attribution, never invent a business or tax rule.
