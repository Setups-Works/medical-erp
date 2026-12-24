---
description: Close out a Marunthagam phase: pages Completed, features Done, board cards Done ("close out P1", "what is left in P4")
---

Same playbook as `.claude/skills/close-phase/SKILL.md` (every AI agent follows the same steps):

1. In `project-management/` run `npm run agent-task -- phase <Pn>`. Missing `.env.local` / `HUB_AGENT_AS` → stop and tell the developer.
2. Sort what is left: free pages → `.agent/workflows/build-page.md`; "cards Done, page not ticked" → check the PR's scope, then `complete-page` (Nitheesh) only if fully built; features whose pages are all Completed → `sync-features` (Nitheesh); features with no page and other cards → `.agent/workflows/build-task.md`; ⚠ unconfirmed rules wait for @prakalya.
3. After each fix re-run `phase <Pn>` and show the new counts. Stop when pages, features and board cards are all full, or say what blocks and who unblocks it.

Never mark a partial page complete, never move a card to Done yourself, no AI attribution, never invent a rule.
