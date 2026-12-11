# Phase close-out: one phase, three tracks

Each developer builds **one page at a time, database + backend + frontend together** ([BUILD_A_PAGE.md](BUILD_A_PAGE.md)). Pages are the unit of delivery, but a phase is **finished** only when three tracks agree:

| Track | Finished when | Where to see it |
|---|---|---|
| Pages | every page of the phase is **Completed** (BE ready + FE ready ticked) | Hub → Pages |
| Features | every feature card of the phase is **Done** | Hub → Features |
| Board | every other card of the phase (foundation, gate, decisions) is **Done** | the phase board |

**Hub → Build plan** (`/build`) shows all three for any phase, the current phase first, and flags where they disagree. `npm run agent-task -- phase <Pn>` prints the same for AI tools, and the `close-phase` skill walks through clearing it.

## Why the tracks drift apart

| Symptom | Cause | Fix |
|---|---|---|
| Both page cards Done, page not ticked | The page was built as a **partial slice** (`finish-page --partial`), so the merge leaves it open on purpose | Build the missing part, then `complete-page`. Never tick a partial page to turn a number green |
| Page Completed, feature still open | Features close by `sync-features`, only when **all** pages listing the feature are Completed | Build the other pages, or run Sync features (Build plan button / `sync-features`) |
| Feature open, no page lists it | The feature has no screen of its own (a rule, a job, a report) | Give it a page or a `build-task`, or close it by hand with a reason |
| Feature open, rule marked ⚠ | The pharmacy or tax rule is unconfirmed | Comment `@prakalya` on the card and stop. Do not guess |
| Board card open after its page merged | The card was not part of a page PR | `build-task` it, or move it with a comment |

## Daily loop (each developer)

1. Open **Build plan**. Read the gate for the current phase.
2. Clear **Needs attention** first (cheap: ticks, syncs, stale cards).
3. Take a free page: copy its build line (or the **AI prompt**, which works in every tool, [AI_BUILD_PROMPT.md](AI_BUILD_PROMPT.md)) and paste it into your AI tool. The AI follows `build-page`: takes the page, builds SQL, backend, frontend in one branch, one PR.
4. After the merge, Nitheesh reviews the PR and the Hub ticks BE / FE ready, completes the page and closes its finished features.
5. Move to the next phase only when its gate is open. Work for a later phase is allowed only as a slice of a page that the current phase needs.

## Who is working on what

Build plan shows **Working now**: every developer's cards In progress or In review, live from the Hub. A feature or card that someone holds shows **Taken · name** and its copy-prompt button is disabled; free ones are listed first. Take something free, so two people never build the same thing. **Waiting for review** has **Accept all**, which accepts every full build in the queue and skips partial slices (they stay open until their missing part is built).

## Roles

| Who | Does |
|---|---|
| Developer | Takes a free page, builds it end to end, one PR |
| AI agent | `build-next` to pick, `build-page` to build, `close-phase` to clear what is left |
| Nitheesh | Reviews and merges (`review-merge` skill, or Hub → Build plan → Waiting for review / Accept page); runs `complete-page` and `sync-features` when a page is genuinely complete |
| QA (Prakalya / Meyyarivu) | Ticks QA passed after testing. Nobody else ticks it |
