# Build a page (page-wise development)

Marunthagam is built **one page at a time, end to end, by one developer with their AI agent**: every feature on the page, its validation, SQL (if needed), backend and frontend, on one branch, in one PR. Nitheesh or Meyyarivu (repository maintainers) review and merge, and **the merge ticks everything on Marunthagam Hub by itself**. The page list is [`docs/product/PAGES.md`](../product/PAGES.md), tracked on Marunthagam Hub → **Pages**.

This playbook is the same for every agent (Claude Code, Antigravity, Codex, Cursor…). The developer only has to say one of:

> **"Build the Medicine details page"** · "build /masters/items/[id]" · "what's next?" · or paste the page row from Hub → Pages:
>
> `Medicine details /masters/items/[id] Complete profile: stock by branch, batches, substitutes CAT-20 …`

and the agent does the rest below. Before anything else, the agent must also follow the root [`AGENTS.md`](../../AGENTS.md).

## The whole flow at a glance

```
developer: "build <page>"  (or "what's next?" → the agent picks the NEXT → page)
  └─ 1. start-page   → takes the page: BE #n + FE #m cards, In progress, brief printed
  └─ 2. read         → every doc in the brief (incl. the validation catalogue)
  └─ 3. branch       → feature/<BE#>-<page> from develop
  └─ 4. build        → every feature · validation (Zod + Bean Validation + DB) · SQL · backend · frontend
  └─ 5. verify       → all checks green
  └─ 6. PR           → one PR into develop with "Hub tasks: #n #m" and the DONE WHEN list ticked
  └─ 7. finish-page  → both checklists ticked, both cards In review, Nitheesh notified.  STOP.
Nitheesh or Meyyarivu (repository maintainers) review and merge
  └─ 8. CI (Hub on merge) → BE ready ✓ · FE ready ✓ · page Completed · its features Done · both cards Done
QA ticks "QA passed" on Hub → Pages by hand.
```

The developer types nothing on the Hub. Nobody ticks BE ready / FE ready / features / Done by hand any more.

## Who builds which page: anyone, in phase order

- **Any developer may take any free page.** First come, first served. The owners in PAGES.md are only a hint ("listed for you"). A page is **taken** while someone holds its open BE / FE card; `start-page` refuses a taken page and names who has it.
- **Phase order.** `npm run agent-task -- next` lists every free page from the current phase on, in PAGES.md order, and marks the first one **NEXT →**. Take that one unless a `foundation` task it needs comes first. Starting a later-phase page prints a warning.
- **Finish first.** Your own page In progress is shown at the top of `next`; finish it before taking another.
- **Shared foundations first.** When several pages need the same piece (a master like HSN / GST, a table like barcodes, an adapter like DrugDB), it is its own board task labelled `foundation`, built with the `build-task` skill before those pages. A page never quietly designs a shared table for everyone else.
- **⚠ rules wait.** A feature marked ⚠ in FEATURES.md needs the rule confirmed (@prakalya) before that part is built.

## One-time setup

- **Each developer:** `project-management/.env.local` (never committed) with `MONGODB_URI` and `HUB_AGENT_AS=<your hub first name>`. See [AGENT_TASK_WORKFLOW.md](AGENT_TASK_WORKFLOW.md). If it is missing, the agent stops and asks; it never invents values.
- **Once for the repo (Nitheesh):** repository secret `HUB_MONGODB_URI` (the Hub's Atlas URL) so the **Hub on merge** workflow (`.github/workflows/hub-on-merge.yml`) can tick the Hub. Without it the workflow only warns, and Nitheesh runs `npm run agent-task -- merged <BE#> <FE#> --pr <url>` by hand.

## 1. Take the page

From `project-management/`:

```bash
npm run agent-task -- start-page "/masters/items/[id]"
```

Accepts the page name or route. If several pages match, it lists them; use the route. It:

- refuses a page someone else is building, or one that is already Completed;
- creates the page's **Backend** and **Frontend** cards if they don't exist (assigned to you, on the phase board), or reuses the linked ones;
- moves both to **In progress** and comments on them;
- prints the **brief**: the page, its features from `FEATURES.md`, the docs to read (including the validation catalogue and every spec that mentions the page, in sub-folders too), what code exists already, a **DONE WHEN** checklist and the steps.

`npm run agent-task -- page "<page>"` prints the same brief without changing anything. **Start page** on Hub → Pages does the same as `start-page` without the brief.

## 2. Read before coding

Read every file in the brief's **READ BEFORE CODING** list, in order, plus the existing code under **WHAT EXISTS**, and match its style.

If a business, pharmacy or tax rule the page needs is not in `docs/`, **comment on the task, mention `@prakalya`, and stop**. Never invent rules.

## 3. Branch

```bash
git switch develop && git pull && git switch -c feature/<BE#>-<page-name>
```

Never commit to `main` or `develop`.

## 4. Build everything the page needs

The brief's **DONE WHEN** list is the definition of done. It has one line per feature on the page, then the layers below. All of it goes in this one PR.

| Layer | Must have |
|---|---|
| **Features** | Every feature ID on the page row, fully working, except ⚠ parts (wait for @prakalya) and features of a later phase (finish with `--partial`, see step 7). |
| **Validation** | Every field rule for this page from the validation catalogue and `VALIDATION_AND_BUSINESS_RULES.md`, in **all four layers**: Zod schema in `packages/validation` (UI), Bean Validation on the request record (API), the service rule (domain), and a DB constraint. Same rule, same message everywhere. |
| **SQL** (only if the data model changes) | New Flyway file `V<yyyyMMddHHmm>__<what>.sql`: `tenant_id`, RLS, audit columns, `version`, constraints for every invariant. Update `docs/database/DATA_MODEL.md`. Never edit an applied migration. |
| **Backend** (`backend/marunthagam-api`) | Every endpoint the page calls, in the right module (`api` package for cross-module use). Request DTO records, service rules, Problem Details errors, audit, idempotency for money/stock. Integration tests (Testcontainers) **including a cross-tenant test**. Regenerate OpenAPI (`contracts/openapi/marunthagam-api.yaml`) and `packages/api-client`. If the page needs no backend work, say so in the PR. |
| **Frontend** (`apps/web`) | The screen from `packages/ui` per `DESIGN_LANGUAGE.md`, wired to the real endpoints through `packages/api-client` and TanStack Query hooks in `features/<name>/queries.ts`. Keyboard operable, 1280 px and 375 px, Light and Dark. MSW mocks only for local dev. Replace any placeholder screen; add the nav entry if the page is new. |
| **Docs** | `DATA_MODEL.md` (schema), folder `AGENTS.md` files you made stale, `docs/planning/CURRENT_STATE.md`. |

## 5. Verify

```bash
cd backend/marunthagam-api && ./mvnw verify
```

```bash
pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:api && pnpm check:nav
```

Fix failures. Never skip or disable tests.

## 6. One PR

Push the branch and open **one PR into `develop`** with the template. It must contain:

- the **title** `feat(<area>): <Hub page name> page · BE #<BE#> FE #<FE#> · <DB | no DB> · <feature IDs>`, for example `feat(compliance): Prescription attachments page · BE #1278 FE #1279 · DB · CMP-03` (add `· partial` for a slice). The page name is the one on Hub → Pages, so Nitheesh sees at a glance which page, which layers (BE, FE, DB) and which features a PR carries. `start-page` prints it and `finish-page` prints it again with `DB` filled in from the branch;
- the line **`Hub tasks: #<BE#> #<FE#>`** (the merge workflow reads it);
- the brief's **DONE WHEN** list with every line ticked;
- screenshots light + dark, test evidence, migration notes;
- **no AI attribution** (no co-author lines, no "Generated with" footers).

## 7. Finish the page

```bash
npm run agent-task -- finish-page "/masters/items/[id]" "what changed · https://github.com/<org>/<repo>/pull/<n> · how verified"
```

It needs the PR link, ticks both cards' checklists, moves both cards to **In review**, and notifies Nitheesh. Then wait for green CI, merge (self-merge gate), confirm the page reads Implemented, and take the next page: the whole sequence is in [PAGE_RUNBOOK.md](PAGE_RUNBOOK.md).

**Only part of the page this phase?** If a feature on the page belongs to a later phase and isn't built, add `--partial`. On merge the cards go to Done but the page stays open; the next slice is started with `start-page` again (it reopens the cards).

## 8. After merge (automatic)

You merge your own PR into `develop` once every CI check is green and you self-reviewed it (self-merge gate, AGENTS.md §8 step 7); Nitheesh or Meyyarivu own merges into `main`. The **Hub on merge** workflow then runs `npm run agent-task -- merged <BE#> <FE#> --pr <url>` as Nitheesh, which:

- ticks **BE ready + FE ready** on Hub → Pages and marks the page **Completed**;
- moves every feature on the page whose pages are **all** Completed to **Done** (Hub → Features);
- moves both cards to **Done**.

It only touches cards that are In review, so a wrong number in the PR can't close other work. Any non-page task named on the `Hub tasks:` line moves to Done the same way. **QA passed** stays a manual tick by QA.

If the PR comes back instead, read the comments (`npm run agent-task -- show <n>`), fix on the same branch, push, and run `finish-page` again.

By hand (if the workflow couldn't run): `npm run agent-task -- merged <BE#> <FE#> --pr <url>` or `complete-page "<page>"` (Nitheesh or Meyyarivu). `sync-features` re-checks every feature (safe to re-run).
