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

export const PHASES = ["P0", "P1", "P2", "P3", "P4", "P5", "P6", "P7"] as const;

export type Drift = {
  kind: "cards-done-not-ticked" | "feature-ready-to-close" | "feature-no-page" | "page-no-cards" | "page-all-features-done";
  title: string;
  detail: string;
  page?: MapItem;
  featureId?: string;
};

export type PhaseReport = {
  phase: string;
  pages: { total: number; done: number; open: MapItem[] };
  features: { total: number; done: number; open: { id: string; name: string; column: string; number: number | null; boardId: string | null; taskId: string | null; why: string }[] };
  board: { total: number; done: number; open: TaskT[] };
  drift: Drift[];
  /** Pages nobody has started, in PAGES.md order: what a developer can take next. */
  free: MapItem[];
  /** Started, not completed. */
  inFlight: MapItem[];
  /** A BE or FE card is In review: a PR is waiting for Nitheesh. */
  inReview: MapItem[];
  ready: boolean;
  percent: number;
};

const isDone = (t: { column: string } | null | undefined) => t?.column === "done";
const phaseOf = (p: MapItem) => String(p.meta.phase ?? "");

/** True when a page has a started BE or FE card (someone holds it). */
export const isStarted = (p: MapItem) => !!(p.tasks?.be || p.tasks?.fe);

export function buildReport(map: ProductMap, phaseTasks: TaskT[], phase: string): PhaseReport {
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
      return { id: f.id, name: i.name, column: f.column, number: f.number, boardId: f.boardId, taskId: f.taskId, why };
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

/**
 * The prompt a developer pastes into any AI tool (Claude Code, Codex, Antigravity, Cursor). It relies only on files in
 * the repo (docs/team/AI_BUILD_PROMPT.md has the full text), never on a tool-specific feature such as sub-agents.
 */
export const buildPromptMulti = (p: Pick<MapItem, "name" | "route">) =>
  [
    `You are building one MENO page: ${p.name} (${p.route}). Deliver it end to end (database, backend, frontend, tests, docs) in ONE branch and ONE pull request.`,
    "Read AGENTS.md first, then follow docs/team/BUILD_A_PAGE.md and docs/team/AI_BUILD_PROMPT.md exactly. Do not ask me for more instructions.",
    `1. cd project-management && npm run agent-task -- start-page "${p.route}" (prints the brief and the exact PR title). Read every doc it lists. Missing rule: comment, mention @prakalya, stop.`,
    "2. git fetch origin && git switch -c feature/<BE#>-<page-name> origin/develop",
    "3. Build in order: database (new Flyway file, RLS, DATA_MODEL.md) → backend (module, validation, audit, cross-tenant tests, regenerate OpenAPI + api-client) → frontend (packages/ui, TanStack Query, Zod, tokens, keyboard, 1280/375, light/dark) → unit + Playwright tests (no skips) → docs.",
    "4. Verify and fix every failure: pnpm sync:develop; ./mvnw verify; pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:hygiene && pnpm check:api && pnpm check:nav.",
    "5. Review your own diff against AGENTS.md section 4. Tick DONE WHEN honestly; anything unbuilt is written as not built and the PR is partial.",
    `6. One PR into develop titled exactly as the brief printed, with "Hub tasks: #<BE> #<FE>". Then npm run agent-task -- finish-page "${p.route}" "what changed · PR link · how verified" (--partial if a later-phase feature is left). No AI attribution. Stop: Nitheesh reviews and merges.`,
  ].join("\n");
