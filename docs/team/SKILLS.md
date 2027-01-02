# Agent skills: what to say to get what

Every skill exists twice with the same steps: `.claude/skills/<name>/SKILL.md` (Claude Code) and `.agent/workflows/<name>.md` (Antigravity). Codex, Cursor and others read `AGENTS.md`, which points here. Say the trigger phrase, or name the skill.

| Skill | Say | What it does |
|---|---|---|
| `ship-page` | "ship the <X> page", or paste a prompt from Hub → Pages + prompts | One page from nothing to merged and **Implemented**: DB, backend, frontend, tests, PR, finish-page, green CI, merge, confirm in the Hub. Runbook: [PAGE_RUNBOOK.md](PAGE_RUNBOOK.md) |
| `ship-all` | "finish the software", "build all pages" | Loops `ship-page` over every free page in phase order, then the open board cards, merging as checks go green |
| `build-page` | "build the <X> page" | Same build, stops at the PR (use when a reviewer should merge) |
| `build-next` | "what should I build next?" | Your open work and the next free page, then starts it |
| `build-task` | "do task 1050" | One non-page Hub card (shared master, adapter, fix, decision) |
| `build-mobile-screen` | "do MF-03", "build the <X> mobile screen", or a prompt from Hub → Mobile app | One foundation part or screen of the phone app |
| `self-review` | "review my changes", "is this ready?" | Checks your diff against the architecture rules and fixes what fails |
| `self-merge` | "merge my PR when green" | The self-merge gate: all checks green, current, reviewed, `--merge`, never `--admin`, never `main`; then confirms the Hub ticked |
| `fix-ci` | "CI failed", "fix the checks" | Reads the failing job log, reproduces locally, fixes the cause on the branch |
| `research-rule` | a missing or ⚠ rule | Web research (official sources first), records source and confidence, builds it as configuration, flags `@prakalya` |
| `accept-page` | "accept the <X> page", or the page prompt on Hub → Pages + prompts when the page is already built | Verifies a page is really built (evidence per feature, merged PR, not partial) and accepts it, or lists what is missing |
| `close-phase` | "close out P3", "what is left in P4" | Diagnoses why a phase gate is closed and clears it |
| `review-merge` | "review the PRs" (maintainers) | Reviews and merges open PRs, makes the Hub agree |
| `audit-software` | "audit the software" | Read-only promised-vs-built gap list in `docs/planning/AUDIT_<date>.md` |
| `release-readiness` | "are we ready to release?" | Evidence per release gate (QA, security, compliance, offline, data, deploy, pilot) |

How they chain for a developer: `ship-all` → `ship-page` (→ `research-rule` when a rule is missing, `self-review` before the PR, `fix-ci` on a red check, `self-merge` when green) → next page. Maintainers add `review-merge`, `close-phase`, `audit-software`, `release-readiness`.

Shared rules in every skill: no AI attribution; never commit to `main` or `develop` directly; never merge into `main`; never move a card to Done or tick a page by hand (the merge workflow does); never invent a rule without a source; nothing hard-coded.
