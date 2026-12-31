---
name: build-next
description: Pick the developer's next Marunthagam work board-wise (any free page, in phase order) and start it. Use when the developer asks "what should I build next?", "what's next for me?", "next task", "what's left in P2?", or types /build-next. Shows their open work, their pages and other tasks in the current phase, then builds the chosen one with build-page (a page) or build-task (any other Hub task).
---

# Build next (pick by board, deliver by page)

Playbook: `docs/team/BUILD_A_PAGE.md` § "Pick by board". In short:

1. From `project-management/`: `npm run agent-task -- next` (or `next P2` for a given phase). If `.env.local` / `HUB_AGENT_AS` is missing, stop and tell the developer.
2. **Finish first.** If section 1 lists work In progress, offer to continue that instead of starting something new. Items In review wait for Nitheesh; don't touch them.
3. Show the developer the top choices from sections 2 (pages: any developer may take any free page, phase order) and 3 (other tasks) in a few lines: name, route or #, and any ⚠ / later-phase note the command printed. Recommend one:
   - a task labelled `foundation` before the pages that need it;
   - otherwise the page marked **NEXT →**;
   - never one whose only remaining work is a ⚠ unconfirmed rule (that needs @prakalya first).
4. When the developer picks (or says "go"):
   - a **page** → follow the `build-page` skill with its route;
   - a **task** (#n) → follow the `build-task` skill with its number.
5. For questions like "where does CAT-02 stand?" use `npm run agent-task -- feature CAT-02`; for "how far is P2?" use `npm run agent-task -- phase P2`. Both are read-only.

Never move a task to Done, never merge into `main` (merge your own PR into `develop` only once every CI check is green: self-merge gate in AGENTS.md §8), no AI attribution: the merge ticks the Hub (`finish-page` hands it over). A page whose features span later phases: build the current phase's slice and finish it with `--partial`.
