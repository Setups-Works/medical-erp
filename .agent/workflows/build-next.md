---
description: Pick the developer's next Marunthagam work board-wise ("what should I build next?") and start it
---

Same playbook as `.claude/skills/build-next/SKILL.md` (every AI agent follows the same steps):

1. In `project-management/` run `npm run agent-task -- next` (or `next P2`). Missing `.env.local` / `HUB_AGENT_AS` → stop and tell the developer.
2. Work In progress in section 1 comes first; In review waits for Nitheesh.
3. Show the top choices from sections 2 (any free page, phase order) and 3 (tasks) with their ⚠ / later-phase notes; recommend a `foundation` task before the pages that need it, else the page marked NEXT →. Skip work blocked only by a ⚠ rule (ask @prakalya).
4. A page → follow `.agent/workflows/build-page.md`; a task → follow `.agent/workflows/build-task.md`.
5. Status questions: `npm run agent-task -- feature <ID>` · `npm run agent-task -- phase <Pn>` (read-only).

Never move a task to Done, never merge into `main` (merge your own PR into `develop` only once every CI check is green: self-merge gate in AGENTS.md §8), no AI attribution: the merge ticks the Hub.
