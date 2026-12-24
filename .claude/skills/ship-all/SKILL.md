---
name: ship-all
description: Work through EVERY open Marunthagam page and board card in phase order until the Hub has nothing left to build, shipping each one (ship-page) and merging as checks go green. Use when someone says "finish the software", "complete everything", "keep going until done", "build all pages", or pastes the finisher prompt from Hub → Ship Marunthagam.
---

# Ship everything

Loop until nothing is left. Prompt text: `docs/team/AGENT_PROMPTS.md` (Finisher).

1. `cd project-management && npm run agent-task -- next`: your open work first, then free pages in phase order. Skip a page whose dependency PR is not merged yet.
2. Run the `ship-page` skill for it. Do not sit idle on CI: start the next page, and before each new page check your open PRs (`gh pr checks <n>`): green → `self-merge`; red → `fix-ci`; pending → leave.
3. Pages of a phase done → its open board cards with the `build-task` skill.
4. `next` shows nothing free and no open card → `npm run agent-task -- phase <Pn>` for every phase, list every open feature and the page holding it, build what is genuinely missing, then report what only maintainers (merge into `main`, accept drift) or sign-off (compliance, pilot, deploy: `release-readiness` skill) can do.

Report after each page: built, PR link, merged or waiting, what is left. No questions.

Rules that stay the same: no AI attribution, never commit to `main` or `develop` directly, never merge into `main`, never move a card to Done or tick a page by hand (the merge does), never invent a business or tax rule without a source.
