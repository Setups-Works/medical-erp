---
description: Nitheesh's reviewer loop: review open developer PRs, merge, make the Hub agree ("review the PRs", "merge all PRs")
---

Same playbook as `.claude/skills/review-merge/SKILL.md`. Only when Nitheesh asks.

1. `gh pr list --state open` → group green / red / conflicting. Mind the 5,000 / hour GitHub API limit.
2. Review each PR against the architecture rules and its DONE WHEN list. Read failing CI jobs before judging (stale OpenAPI yaml, duplicate Flyway version, shared E2E failures).
3. Merge one at a time with `gh pr merge <n> --merge`, re-checking mergeability after each.
4. Rerun cancelled `hub-on-merge.yml` runs; then `npm run agent-task -- phase <Pn>`, `complete-page` only for fully built pages, `sync-features`. Never tick QA passed or a partial page.
5. Report merged / skipped / Hub counts / each developer's next page.
