import type { MapFeature, MapItem, ProductMap } from "./product";
import type { TaskT } from "./types";

/**
 * Phase gate: a phase is finished only when its three tracks agree.
 *   Pages    every page of the phase is Completed (BE + FE ready ticked)
 *   Features every feature card of the phase is Done
 *   Board    every other card of the phase (foundation, gate, decisions) is Done
 * The report lists what is stuck and why, so one developer (or agent) can clear the phase page by page.
 * Pure functions: the Build page and any future CLI share them.
 */

export const PHASES = ["P0", "P1", "P2", "P3", "P4", "P5", "P6", "P7", "P8"] as const;

export type Drift = {
  kind: "cards-done-not-ticked" | "feature-ready-to-close" | "feature-no-page" | "page-no-cards" | "page-all-features-done";
  title: string;
  detail: string;
  page?: MapItem;
  featureId?: string;
};

export type WorkItem = { kind: "page" | "feature" | "card"; label: string; sub: string; column: string; href: string };

const ACTIVE = new Set(["in_progress", "review", "qa"]);
/** Name of whoever has a started, not-done card on this page; null when nobody is working on it. */
export function pageHolder(p: MapItem): string | null {
  for (const c of [p.tasks?.be, p.tasks?.fe]) if (c && ACTIVE.has(c.column) && c.assignee) return c.assignee;
  return null;
}

/** A page that lists a feature: its state and the other features still open on it. */
export type FeaturePage = { name: string; route: string; done: boolean; otherOpen: string[] };

export type PhaseReport = {
  phase: string;
  pages: { total: number; done: number; open: MapItem[] };
  features: { total: number; done: number; open: { id: string; name: string; column: string; number: number | null; boardId: string | null; taskId: string | null; why: string; pages: FeaturePage[]; holder: string | null }[] };
  board: { total: number; done: number; open: TaskT[] };
  drift: Drift[];
  /** Pages nobody has started, in PAGES.md order: what a developer can take next. */
  free: MapItem[];
  /** Started, not completed. */
  inFlight: MapItem[];
  /** Who is working on what right now (cards In progress / In review), so the next developer takes something free. */
  working: { who: string; items: WorkItem[] }[];
  /** A BE or FE card is In review: a PR is waiting for Nitheesh. */
  inReview: MapItem[];
  ready: boolean;
  percent: number;
};

const isDone = (t: { column: string } | null | undefined) => t?.column === "done";
const phaseOf = (p: MapItem) => String(p.meta.phase ?? "");

/** True when a page has a started BE or FE card (someone holds it). */
export const isStarted = (p: MapItem) => !!(p.tasks?.be || p.tasks?.fe);

export function buildReport(map: ProductMap, phaseTasks: TaskT[], phase: string, names: Map<string, string> = new Map()): PhaseReport {
  const pages = map.pages.filter((p) => phaseOf(p) === phase);
  const donePages = pages.filter((p) => p.checked);
  const open = pages.filter((p) => !p.checked);

  // A feature item carries exactly one feature (its card); the item itself has the readable name.
  const features = map.features.filter((i) => i.features[0]?.phase === phase);
  const doneFeatures = features.filter((i) => i.features[0].column === "done");
  const pagesOf = new Map<string, MapItem[]>();
  for (const p of map.pages) for (const f of p.features) pagesOf.set(f.id, [...(pagesOf.get(f.id) ?? []), p]);

  const featureOpen = features
    .filter((i) => i.features[0].column !== "done")
    .map((i) => {
      const f: MapFeature = i.features[0];
      const ps = pagesOf.get(f.id) ?? [];
      const left = ps.filter((p) => !p.checked);
      const why = !ps.length
        ? "No page lists it: give it a page or close it by hand"
        : left.length
          ? `Waiting on ${left.map((p) => p.route).join(", ")}`
          : "All its pages are Completed: sync features";
      // Held when a page that lists it is being built, or its own card is being worked on.
      const own = ACTIVE.has(f.column) ? (names.get(f.assignees[0] ?? "") ?? null) : null;
      const holder = left.map(pageHolder).find(Boolean) ?? own;
      return { id: f.id, name: i.name, column: f.column, number: f.number, boardId: f.boardId, taskId: f.taskId, why, pages: ps.map((p) => ({ name: p.name, route: p.route, done: !!p.checked, otherOpen: p.features.filter((x) => x.column !== "done" && x.id !== f.id).map((x) => x.id) })), holder };
    });

  const boardTasks = phaseTasks.filter((t) => !t.featureId);
  const boardOpen = boardTasks.filter((t) => t.column !== "done");

  const drift: Drift[] = [];
  for (const p of open) {
    const be = p.tasks?.be;
    const fe = p.tasks?.fe;
    if (be && fe && isDone(be) && isDone(fe)) {
      drift.push({
        kind: "cards-done-not-ticked",
        title: p.name,
        detail: `BE #${be.number} and FE #${fe.number} are Done but the page is not ticked. Tick it only if the page is fully built, not a partial slice.`,
        page: p,
      });
    } else if (!be && !fe && p.features.length && p.features.every((f) => f.column === "done")) {
      drift.push({ kind: "page-all-features-done", title: p.name, detail: "Every feature on it is Done but the page was never ticked.", page: p });
    }
  }
  for (const f of featureOpen) {
    const ps = pagesOf.get(f.id) ?? [];
    if (!ps.length) drift.push({ kind: "feature-no-page", title: `${f.id} ${f.name}`, detail: f.why, featureId: f.id });
    else if (ps.every((p) => p.checked)) drift.push({ kind: "feature-ready-to-close", title: `${f.id} ${f.name}`, detail: f.why, featureId: f.id });
  }

  const working = new Map<string, WorkItem[]>();
  const add = (who: string | null | undefined, item: WorkItem) => who && working.set(who, [...(working.get(who) ?? []), item]);
  for (const p of open) {
    const who = pageHolder(p);
    const card = p.tasks?.be && ACTIVE.has(p.tasks.be.column) ? p.tasks.be : p.tasks?.fe;
    add(who, { kind: "page", label: p.name, sub: p.route, column: card?.column ?? "in_progress", href: card ? `/boards/${card.boardId}?task=${card.taskId}` : "/pages" });
  }
  for (const t of boardOpen) {
    if (ACTIVE.has(t.column)) add(names.get(t.assignees[0] ?? ""), { kind: "card", label: t.title, sub: `#${t.number}`, column: t.column, href: `/boards/${t.boardId}?task=${t.id}` });
  }
  for (const f of featureOpen) {
    if (ACTIVE.has(f.column) && f.taskId && f.boardId && f.holder) add(f.holder, { kind: "feature", label: f.name, sub: f.id, column: f.column, href: `/boards/${f.boardId}?task=${f.taskId}` });
  }

  const free = open.filter((p) => !isStarted(p));
  const inFlight = open.filter(isStarted);
  const inReview = open.filter((p) => p.tasks?.be?.column === "review" || p.tasks?.fe?.column === "review");
  const total = pages.length + features.length + boardTasks.length;
  const done = donePages.length + doneFeatures.length + (boardTasks.length - boardOpen.length);

  return {
    phase,
    pages: { total: pages.length, done: donePages.length, open },
    features: { total: features.length, done: doneFeatures.length, open: featureOpen },
    board: { total: boardTasks.length, done: boardTasks.length - boardOpen.length, open: boardOpen },
    drift,
    free,
    inFlight,
    inReview,
    working: [...working.entries()].map(([who, items]) => ({ who, items })).sort((a, b) => b.items.length - a.items.length || a.who.localeCompare(b.who)),
    ready: total > 0 && open.length === 0 && featureOpen.length === 0 && boardOpen.length === 0,
    percent: total ? Math.round((done / total) * 100) : 0,
  };
}

/** The first phase that still has an open page, feature or board card. */
export function currentPhase(map: ProductMap, tasksByPhase: Record<string, TaskT[]>): string {
  for (const ph of PHASES) {
    const r = buildReport(map, tasksByPhase[ph] ?? [], ph);
    if (r.pages.total + r.features.total + r.board.total > 0 && !r.ready) return ph;
  }
  return PHASES[PHASES.length - 1];
}

/** The line a developer pastes into Claude Code, Codex, Cursor or Antigravity to build one page. */
export const buildPrompt = (p: Pick<MapItem, "name" | "route">) => `build the ${p.name} page (${p.route})`;

export const RULES =
  "Rules: never hard-code business values (tax rates, units, schedules, states, option lists, limits, number formats come from configuration tables, tenant settings or the API; check permissions, never role names). Money is BigDecimal / decimal.js, never double. Validate in four layers (Zod, Bean Validation, service rule, DB constraint). Every tenant table has tenant_id + RLS and every endpoint a cross-tenant test. Search the code first and reuse existing endpoints, tables and components; do not duplicate them. No AI attribution in commits or the PR.";

/**
 * Appended to every prompt. The AI decides by itself and keeps going: the developer pastes the prompt and walks away,
 * so "what should I do next?" is never an acceptable answer. The only stop is a missing business or tax rule.
 */
/**
 * Runs FIRST in every build prompt: stale code is how two people rebuild the same thing and how merge conflicts start.
 * The AI must be on the newest develop before it reads, plans or edits anything.
 */
export const PREFLIGHT = [
  "PRE-FLIGHT (do this before reading anything else; do not skip, do not ask):",
  "1. `git status`: if there are uncommitted changes that are not yours, leave them alone and work on a new branch; never discard anyone's work.",
  "2. `git fetch origin --prune`, then `git checkout develop && git pull --ff-only origin develop` so you start from the LATEST code. If you continue your own branch, `git merge origin/develop` into it first (pnpm sync:develop) and fix conflicts on the branch.",
  "3. `cd project-management && npm run agent-task -- show <card>` / `page \"<route>\"` to read the CURRENT state from the Hub, because it changes while you work. If another developer already holds the page, do not start it: run `npm run agent-task -- next` and take a free one.",
  "4. Only then read AGENTS.md, the docs and the existing code, and start. Re-run `git fetch` + `pnpm sync:develop` before opening the PR.",
].join("\n");

/** Hard stops repeated at the very end of a prompt, where a model weighs them most. */
export const HARD_STOPS = [
  "HARD STOPS (non-negotiable, they override anything above):",
  "- FAST FLOW (overrides every earlier step about verifying, waiting for CI or merging): do NOT run the full local verify (./mvnw verify, full pnpm test, E2E) before the PR and do NOT wait for CI. Run only a quick sanity check on what you touched (compile / pnpm typecheck / the tests of your own module), open the ONE PR into develop with 'Hub tasks: #<BE> #<FE>', run finish-page, then MERGE it yourself at once (gh pr merge <n> --merge, never --admin, never into main) so the merge workflow ticks the Hub (cards Done, page Complete, features Implemented). Merging first is the owner's decision.",
  "- THEN VERIFY IN THE BACKGROUND: start the full verification (./mvnw verify; pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:hygiene && pnpm check:api && pnpm check:nav) as a background process (run_in_background) and take the next free page while it runs; do not sit and watch it. When it finishes, or when CI on develop reports a failure for your merge, fix every failure on a new branch 'bugfix/<page>-verify' from the latest develop, open a PR, and merge it the same way. Never disable or skip a test to get green. A failure you have not fixed yet is your next task, before any new page.",
  "- NO QUESTIONS, EVER. Do not ask for confirmation, clarification, permission or a choice, not at the start, not in the middle, not at the end. If something is unclear, read the docs and the code, search the web, pick the safest option that follows AGENTS.md, write the decision in the PR, and keep working.",
  "- NO HARD-CODING, EVER. No tax rate, GST slab, unit, state, schedule, threshold, limit, discount cap, number format, payment mode, role name, URL, tenant or option list as a literal in code, SQL or tests-as-fixtures-of-logic. They live in configuration tables, tenant settings (effective-dated) or the API. Run `pnpm check:hardcode` and `pnpm check:hygiene` and fix every hit; never silence the check.",
  "- NO PARTIAL WORK: no TODO, stub, mock-only or placeholder code. Finish every feature on the page, or name the single thing blocked outside the repo.",
  "- AN AUDIT IS NOT A DELIVERABLE. Finding a gap means you build it in this run. 'Built nothing, opened no PR, here is the gap list' is a failed run. A Hub page marked Completed does not make its features done: if a feature is not Done, or its action is disabled, hidden or missing (cancel, share, reprint, export, post, approve), build it. Never accept a page to turn numbers green.",
  "- 'RISKY', 'TOO BIG' AND 'NEEDS ANOTHER PAGE' ARE NOT BLOCKERS. Stock and money work is built the AGENTS.md section 4 way (ledger rows, BigDecimal, idempotency key, immutable posted documents, audit, cross-tenant test), not skipped. A missing prerequisite (a sales return, credit note, number series, messaging channel, another page such as the bill reprint page) is built FIRST in the same run, then you return to the page. An external provider you cannot reach (WhatsApp, SMS) is built as a port plus a provider adapter configured through tenant settings, real wired and tested with a fake; only the provider account or key is outside the repo, name that and nothing else.",
  "- GIT SAFETY: never run `git rm`, `git reset`, `git checkout -- .`, `git restore .`, `git clean`, `git stash drop` or `git branch -D` in the developer's checkout, and never touch files or branches you did not create. Work on your own branch from `origin/develop`. If you need an isolated copy, use `git worktree add` on a new branch under .claude/worktrees/ and remove only that worktree and branch when done.",
].join("\n");

export const AUTONOMY = [
  "AUTONOMY (important): I will not answer questions. Never end with a question or a list of options. Decide with these rules and keep going until the work is done.",
  "- First check what already exists on develop (git log, the page's code, tests, merged PRs) and compare it with the FEATURES.md row and the page's DONE WHEN. Something already merged is not a reason to stop: it tells you what is left.",
  "- If part is missing, build exactly that part on the existing page (database → backend → frontend → tests → docs) in one branch and one PR.",
  "- If the feature itself is built but other features on the same page are still open, those keep the page and the feature open: build them too, in the same PR.",
  "- If really nothing is missing, do not wait for me: comment on the Hub card with the evidence (PR links, tests) and `@nitheesh this can be accepted (complete-page / sync-features)`, then finish with a short result.",
  "- A missing or unconfirmed business, tax or legal rule (⚠): do not ask me and do not stop. (1) Look in docs/compliance/RESEARCHED_ANSWERS.md and RULES_TO_CONFIRM.md first. (2) If there is no answer, search the web yourself: official sources first (GST portal / CBIC notifications, CDSCO and state drug-control rules, gazette, Income Tax department), then professional sources; send only generic questions to the search, never project, customer or patient details. (3) Write what you found into docs/compliance/RESEARCHED_ANSWERS.md with the source URL, the date and a confidence (A primary source read · B several consistent secondary sources · C single or conflicting source), and keep the ⚠ at its source row as a note (it never blocks the work). (4) Build it as configuration (effective-dated config table or contracts/reference-data seed, never a constant in code). With confidence C, or sources that disagree, ship it OFF by default behind a tenant setting. (5) Add a short FYI comment on the Hub card with the answer, sources and confidence, and say 'researched, decided by the AI' in the PR. Nobody has to approve it and you never wait for anyone: you decide, you build, you ship; nobody signs off first and nothing waits for anyone. Never invent a rule without a source.",
  "- Anything else you do not know: search the web yourself (official sources first, generic queries only) and decide; never ask me and never offer to continue. A page another developer holds (the Hub shows Started by / Building) is never taken: pick a free page with `next`; continue only pages held by you. A confidence-C rule ships OFF behind a tenant setting, never ON.",
  "- Finish with a result only: what you built, what already existed, what waits and why, the PR link. No questions.",
  HARD_STOPS,
].join("\n");

/** The prompt a developer pastes into any AI tool for a whole page (docs/team/AI_BUILD_PROMPT.md has the long form). */
export const buildPromptMulti = (p: Pick<MapItem, "name" | "route">) =>
  [
    PREFLIGHT,
    `You are building one Marunthagam page: ${p.name} (${p.route}). Deliver it end to end (database, backend, frontend, tests, docs) in ONE branch and ONE pull request.`,
    "Read AGENTS.md first, then follow docs/team/BUILD_A_PAGE.md and docs/team/AI_BUILD_PROMPT.md exactly.",
    `1. cd project-management && npm run agent-task -- start-page "${p.route}" (prints the brief and the exact PR title). Read every doc it lists.`,
    "2. git fetch origin && git switch -c feature/<BE#>-<page-name> origin/develop",
    "3. Build in order: database (new Flyway file, RLS, DATA_MODEL.md) → backend (module, validation, audit, cross-tenant tests, regenerate OpenAPI + api-client) → frontend (packages/ui, TanStack Query, Zod, tokens, keyboard, 1280/375, light/dark) → unit + Playwright tests (no skips) → docs.",
    "4. Verify and fix every failure: pnpm sync:develop; ./mvnw verify; pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:hygiene && pnpm check:api && pnpm check:nav.",
    "5. Review your own diff against AGENTS.md section 4. Tick DONE WHEN honestly; anything unbuilt is written as not built and the PR is partial.",
    `6. One PR into develop titled exactly as the brief printed, with "Hub tasks: #<BE> #<FE>". Then npm run agent-task -- finish-page "${p.route}" "what changed · PR link · how verified" (--partial if a later-phase feature is left). Stop: Nitheesh reviews and merges.`,
    RULES,
    AUTONOMY,
  ].join("\n");

/**
 * Prompt for ONE feature (e.g. CAT-01): the AI works on the real page that lists it, never a new screen, and decides by
 * itself what is left (built, partly built or nothing) instead of asking. Features no page lists go to `agent-task feature`.
 */
export function buildFeaturePrompt(f: { id: string; name: string; number: number | null; pages: FeaturePage[] }, phase: string): string {
  const head = `Finish ONE feature: ${f.id} · ${f.name}${f.number ? ` (Hub card #${f.number}, phase ${phase})` : ""}.`;
  const card = f.number ? `#${f.number}` : "<card#>";
  if (!f.pages.length) {
    return [
      PREFLIGHT,
      head,
      "No page lists this feature yet. Do NOT invent a screen. Read AGENTS.md, then from project-management/ run: npm run agent-task -- feature " + f.id,
      "Then decide yourself: if it clearly belongs on an existing page, add it to that page (and to docs/product/PAGES.md in your PR) and build it there; if it is a backend job, rule or report, follow .claude/skills/build-task or .agent/workflows/build-task.md.",
      RULES,
      AUTONOMY,
    ].join("\n");
  }
  // Work on a page that is not Completed; fall back to the first one when all are (the feature then needs a sync, or a gap check).
  const target = f.pages.find((p) => !p.done) ?? f.pages[0];
  const where = f.pages
    .map((p) => `- ${p.name} (${p.route}): ${p.done ? "page Completed" : "page still open"}${p.otherOpen.length ? `; other open features on it: ${p.otherOpen.join(", ")}` : ""}`)
    .join("\n");
  return [
    PREFLIGHT,
    head,
    "It lives on these EXISTING pages. Change the real screen, endpoints and tables; never create a new page or a stand-alone screen, and do not break what already works:",
    where,
    `Working page: ${target.name} (${target.route}).`,
    "Read AGENTS.md, docs/team/BUILD_A_PAGE.md and the FEATURES.md row for " + f.id + ".",
    `1. cd project-management && npm run agent-task -- feature ${f.id}   (card, pages, what is left), then npm run agent-task -- start-page "${target.route}"   (takes the page, prints the brief; if you already hold it, continue on its branch).`,
    "2. Audit first: what is already built for this feature and page on develop? Build only the gap, in order: database (new Flyway file only if the data model changes) → backend (module, validation, audit, cross-tenant tests, regenerate OpenAPI + api-client) → frontend (the page's existing components, packages/ui, TanStack Query, Zod, tokens, keyboard, 1280/375, light/dark) → tests (unit + Playwright, no skips) → docs (folder AGENTS.md, CURRENT_STATE.md, DATA_MODEL.md).",
    "3. Verify and fix every failure: pnpm sync:develop; ./mvnw verify; pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:hygiene && pnpm check:api && pnpm check:nav.",
    `4. One PR into develop titled: feat(<area>): ${target.name} page · BE #<n> FE #<n> · DB | no DB · ${[f.id, ...target.otherOpen].join(" ")}${target.otherOpen.length ? "" : " · partial"}   (drop "partial" only when every feature on the page is built). Line "Hub tasks: #<BE> #<FE>". Then npm run agent-task -- finish-page "${target.route}" "what changed · PR link · how verified" (--partial if a feature is left). Stop for Nitheesh's review.`,
    `If nothing is missing, comment on card ${card} instead: npm run agent-task -- comment ${f.number ?? "<card#>"} "<evidence> @nitheesh this can be accepted".`,
    RULES,
    AUTONOMY,
  ].join("\n");
}

/** Prompt for a non-page board card (foundation work, decision, QA, compliance confirmation). */
export function buildTaskPrompt(t: { number: number; title: string }, phase: string): string {
  return [
    PREFLIGHT,
    `Do ONE Hub task: #${t.number} · ${t.title} (phase ${phase}).`,
    "Read AGENTS.md, then follow .claude/skills/build-task/SKILL.md (or .agent/workflows/build-task.md): from project-management/ run npm run agent-task -- show " + t.number + ", then start " + t.number + ", do the checklist, tick items only when really finished, comment progress.",
    "Build it in the right folder (read that folder's AGENTS.md). Change existing code where it lives; do not add a parallel copy.",
    `Verify (backend ./mvnw verify; frontend pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode), open one PR into develop with the line "Hub tasks: #${t.number}", then npm run agent-task -- review ${t.number} "what changed · PR link · how verified". Stop for Nitheesh's review.`,
    RULES,
    AUTONOMY,
  ].join("\n");
}
