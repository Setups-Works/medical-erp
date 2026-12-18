---
description: Merge your own PR into develop safely under the self-merge gate (AGENTS.md §8 step 7): only when every CI check is green, the branch is current and you reviewed it
---

Same playbook as `.claude/skills/self-merge/SKILL.md` (every AI agent follows the same steps):

The gate, all of it, or do not merge:

1. `gh pr view <n> --json baseRefName,mergeable,reviewDecision,statusCheckRollup`: base is `develop` (never `main`: that is Nitheesh or Meyyarivu), mergeable, no unresolved review comment.
2. `gh pr checks <n>`: **every** check green. Any red → `fix-ci` skill. Any pending → do not merge; start other work and come back.
3. Branch up to date with `develop` (`pnpm sync:develop` and push if it moved; wait for checks again).
4. The `self-review` skill passed on the final diff; `finish-page` (or `review <card#>`) already ran so the cards are In review.
5. `gh pr merge <n> --merge`. Never `--admin`, never override a required check, never force-push. Refused (branch protection, required review, conflict) → fix the cause or comment on the card for a maintainer; never route around it.
6. Confirm: about a minute later `npm run agent-task -- page "<route>"` (or `show <card#>`) shows Done / Completed. Never move a card or tick a page by hand.

A green CI does not check pharmacy, tax or stock rules: that is what `self-review` is for.

Never commit to `main` or `develop` directly, never merge into `main`, never move a card to Done by hand, no AI attribution, never invent a rule without a source.
