# project-management (Marunthagam Hub) — AGENTS.md

Internal team tool, **not part of the Marunthagam product**. Owner: Nitheesh. Read `README.md` first.

## Layout

```
src/app/(app)/        Signed-in pages: home, ship (whole-software view, release gates, prompts), not-built (gaps checked in code, `src/lib/not-built.ts`; who is on each and what is done is `GapState` in the database, `src/lib/gap-state.ts` + `/api/gaps`, set by copying a prompt and by a merged PR's `Gaps: <id>` line, plus on-screen notices scanned by `scripts/scan-not-built.mjs`), qa (manual testing: every page, endpoint and end-to-end flow with steps, tester, OK / Bug / Blocked / Skip; `src/lib/qa.ts`, cases in `src/lib/qa-cases.ts` + hand-written `src/lib/qa-flows.ts`, facts read from PAGES.md, apps/web and the OpenAPI file by `scripts/build-qa.mjs`; endpoint checks are sent to staging from the page by `src/lib/qa-send.ts`, signed in as the shared test business kept by `src/lib/qa-account.ts`), ship/pages (every page + its features + one copyable prompt, Accept page / Sync features), boards, boards/[id], my-tasks, team, activity, settings
src/app/login/        Sign-in page; forgot-password/ + reset-password/ (email link)
src/app/api/          Route handlers: auth, users, boards, tasks, comments, activity, notifications, stats, events (SSE)
src/components/       Shell, kanban, task-card, task-dialog, comments, feeds, date-picker, ui (primitives)
src/lib/              ship (all-pages view, prompts, completeness bar, release gates), db (Mongo connection), models (Mongoose), session (jose), api (route wrapper), events (live bus), mail (SMTP),
                      actions (activity/notify/mentions), seed-runner (imports ../docs), client (SWR hooks), types
scripts/seed.ts       npm run seed: re-import the plan
scripts/agent-task.ts npm run agent-task: AI agents start/tick/comment/review a task by number (docs/team/AGENT_TASK_WORKFLOW.md)
```

## Rules

1. Same design language as Marunthagam (`../docs/design/DESIGN_LANGUAGE.md`): tokens in `src/app/globals.css` only, Light/Dark, no raw hex in components, lucide icons, no native alert/confirm/date inputs.
2. Every API route goes through `route()` in `src/lib/api.ts` (session check + error mapping) and validates input with Zod.
3. Every mutation must call `logActivity`, `publish(...)` (live update) and `notify` where a person is affected.
4. Never put real emails, passwords or connection strings in code. They belong in `.env.local` (`HUB_TEAM_EMAILS`, `SEED_DEFAULT_PASSWORD`, `MONGODB_URI`, `HUB_SMTP_*`).
5. Branch + PR like the rest of the repo. Never push to `main`.
6. Prompts live in `src/lib/ship.ts` (`COMPLETE_BAR`, `pageAllFeaturesPrompt`, `PROMPTS`). Change them there, then regenerate `docs/team/AGENT_PROMPTS.md`. Prompts of the phone app live in `src/lib/mobile.ts`; their facts come from `docs/mobile/screens.json` (`node scripts/mobile/build-plan.mjs`). A prompt must make the AI finish every feature of a page and must never tell it to tick, accept or merge.
7. QA results are stored against case keys (`<target>#<case id>`). Never rename a case id or a flow id: its results would be lost. A bug makes a card on the `qa-bugs` board; passing every check of a page ticks its "QA passed".
8. The QA sender only calls catalogue endpoints on `HUB_QA_API` (staging by default). Never take the host or a full address from the browser, and never point it at production.
