import { AUTONOMY, HARD_STOPS, PHASES, PREFLIGHT, RULES, type PhaseReport } from "./phase-gate";
import { mobilePagePrompt } from "./mobile";
import type { MapItem, ProductMap } from "./product";

/**
 * "Ship Marunthagam" view: the whole software on one screen. Pure functions over the same product map and phase reports the
 * Build plan uses, so the numbers can never disagree with it. Nothing here is a business value: phases, owners and
 * counts all come from the Hub data; only the wording of the playbook lives in code.
 */

export type Totals = { done: number; total: number; percent: number };
export type Overall = { pages: Totals; features: Totals; board: Totals; all: Totals };

const tot = (done: number, total: number): Totals => ({ done, total, percent: total ? Math.round((done / total) * 100) : 0 });

export function overall(reports: Record<string, PhaseReport>): Overall {
  let pd = 0, pt = 0, fd = 0, ft = 0, bd = 0, bt = 0;
  for (const ph of PHASES) {
    const r = reports[ph];
    if (!r) continue;
    pd += r.pages.done; pt += r.pages.total;
    fd += r.features.done; ft += r.features.total;
    bd += r.board.done; bt += r.board.total;
  }
  return { pages: tot(pd, pt), features: tot(fd, ft), board: tot(bd, bt), all: tot(pd + fd + bd, pt + ft + bt) };
}

/** A page that is the reason features stay open: finishing it closes them all at once. */
export type Unlocker = { page: MapItem; phase: string; holds: string[]; owner: string; state: "free" | "started" | "review" };

/**
 * Open features grouped by the open page that holds them. A page that holds many features is the fastest way to
 * turn the board green, so it is listed first. Features with no page are returned separately (they need a decision).
 */
export function unlockers(map: ProductMap, reports: Record<string, PhaseReport>): { pages: Unlocker[]; orphans: { id: string; name: string; phase: string }[] } {
  const byPage = new Map<string, Unlocker>();
  const orphans: { id: string; name: string; phase: string }[] = [];
  for (const ph of PHASES) {
    const r = reports[ph];
    if (!r) continue;
    for (const f of r.features.open) {
      const open = f.pages.filter((p) => !p.done);
      if (!f.pages.length) orphans.push({ id: f.id, name: f.name, phase: ph });
      for (const op of open) {
        const page = map.pages.find((p) => p.route === op.route && p.name === op.name);
        if (!page) continue;
        const u = byPage.get(page.id) ?? { page, phase: String(page.meta.phase ?? ""), holds: [], owner: String(page.meta.backend || page.meta.frontend || "No owner"), state: "free" as const };
        if (!u.holds.includes(f.id)) u.holds.push(f.id);
        byPage.set(page.id, u);
      }
    }
  }
  const list = [...byPage.values()].map((u) => {
    const cols = [u.page.tasks?.be?.column, u.page.tasks?.fe?.column];
    const state: Unlocker["state"] = cols.includes("review") ? "review" : u.page.tasks?.be || u.page.tasks?.fe ? "started" : "free";
    return { ...u, state };
  });
  return { pages: list.sort((a, b) => b.holds.length - a.holds.length), orphans };
}

/* ---------------------------------------------------------------- prompts */

const SHARED_RULES = [
  "NEVER ASK, NEVER STOP: do not end with a question, an offer (\"say if you want me to carry on\") or a list of options, and do not stop before the page is fully done. Anything you do not know (a rule, a format, a limit, how another product works, a library, an official notification): search the web yourself, official sources first, generic queries only, and decide. A page another developer holds (the Hub shows Started by / Building) is NEVER taken: pick a free page with `next`. Continue only pages held by you. A confidence-C rule always ships OFF behind a tenant setting; you never decide to ship it ON. Report only the result.",
  "Never hard-code business values: tax rates, units, schedules, states, thresholds, option lists, number formats come from configuration tables, tenant settings or the API. Check permissions, never role names.",
  "Money is BigDecimal / decimal.js, never double or JS number. Validate in four layers (Zod, Bean Validation, service rule, DB constraint). Every tenant table has tenant_id + RLS; every endpoint has a cross-tenant test.",
  "Reuse what exists: search the code first; do not create a parallel copy of an endpoint, table or component.",
  "A missing or unconfirmed business, tax or legal rule: do not ask and do not guess. Check docs/compliance/RESEARCHED_ANSWERS.md, then search the web (official sources first, generic queries only, no project or patient data), record it there with source URL, date and confidence A/B/C, build it as configuration (confidence C defaults OFF as a tenant setting, which is a default, not a stop), and add a short FYI comment on the Hub card. Nobody signs off first and you never wait for anyone: you decide.",
  "No AI attribution anywhere (no Co-Authored-By, no 'Generated with'). Never commit to main or develop directly. Self-merge gate (owner decision): you may merge your own PR into `develop` yourself, right after the quick sanity check (owner decision: merge first, verify in the background, fix forward): the branch is up to date with `develop` and you self-reviewed the diff against AGENTS.md §4. Do not wait for CI. Use `gh pr merge <n> --merge`; never `--admin`, never `--admin`-bypass branch protection, never merge into `main` (releases to `main` stay with Nitheesh or Meyyarivu). Never move a card to Done yourself: the merge workflow does it.",
].map((x) => `- ${x}`).join("\n");


/**
 * The "complete" bar every page must meet. It is the page-level form of the release gates, so when every page meets it
 * the software only needs the cross-cutting sign-offs (pilot, compliance, deploy) to be complete.
 */
export const COMPLETE_BAR = [
  "COMPLETE MEANS ALL OF THIS (do not finish before every line is true; no TODOs, stubs, placeholder data or mock-only code):",
  "- Every feature on the page works end to end against the real API: create, read, update, list, search, validation errors, empty / loading / error states, permissions per role, audit trail.",
  "- Database, backend and frontend all exist for it: migration with RLS, module endpoints with a cross-tenant test, screen wired through the generated api-client.",
  "- Validation in four layers; nothing hard-coded (rates, units, schedules, states, limits, option lists come from configuration or the API); `pnpm check:hardcode` and `check:hygiene` are green.",
  "- Money and stock are exact and ledger-based; posted documents are immutable; offline-capable screens (counter billing) use client UUIDs and idempotency keys and work without a network.",
  "- Tests: unit tests for every business rule, an integration test per endpoint, a Playwright spec for the page; none skipped. Keyboard operable, 1280 and 375 wide, light and dark.",
  "- Docs updated: folder AGENTS.md, CURRENT_STATE.md, DATA_MODEL.md, OpenAPI + api-client regenerated, and the Hub brief's DONE WHEN list ticked honestly.",
  "- Anything that depends on a business or tax rule you could not confirm is built as configuration (confidence C defaults OFF), recorded in RESEARCHED_ANSWERS.md, and noted in an FYI comment. It never blocks the page.",
].join("\n");

export const FINISH_ALL_PROMPT = [
  PREFLIGHT,
  "You are the Marunthagam finisher. Your job: take EVERY page of the software to Completed, in phase order, until the Hub has nothing left to build.",
  "Read AGENTS.md, then docs/team/SHIP_MENO.md.",
  "LOOP:",
  "0. Follow docs/team/PAGE_RUNBOOK.md for every page: identity, take, audit, database, backend, frontend, tests, verify, PR, finish-page BEFORE merging, wait for green, merge, confirm the page reads Implemented in the Hub.",
  "1. cd project-management && npm run agent-task -- next   (your open work first, then free pages in phase order). A page that depends on an unmerged PR is skipped for now.",
  "2. Complete that page with EVERY feature on it (build-page skill, docs/team/BUILD_A_PAGE.md): one branch, one PR, then finish-page. Do not sit idle on CI: start the next page, and merge each earlier PR yourself once its checks are green (self-merge gate).",
  "3. Repeat from step 1. When a PR you opened is sent back or CI fails, fix it on its branch before taking new work.",
  "4. Board cards count too: the phase gate needs every foundation, decision, QA and compliance card Done. After the pages of a phase, take its open board cards with the build-task skill (npm run agent-task -- show <n>, start <n>, review <n>); the card list is on Hub → Pages + prompts.",
  "5. When `next` shows no free page and no open board card in any phase: run npm run agent-task -- phase <Pn> for every phase, list every open feature and which page holds it, build what is genuinely missing, and report what only the maintainers can do (merge, complete-page, sync-features) and what only sign-off can do (compliance, pilot, deploy: docs/team/SHIP_MENO.md release gates).",
  COMPLETE_BAR,
  SHARED_RULES,
  HARD_STOPS,
  "Report after each page: what you built, PR link, what is left. No questions.",
].join("\n");

export const BUILDER_PROMPT = [
  PREFLIGHT,
  "You are a Marunthagam builder. Your job: take the next free page and ship it end to end (database, backend, frontend, tests, docs) in ONE branch and ONE pull request, then keep going with the next one.",
  "Read AGENTS.md first.",
  "LOOP (repeat until the Hub says nothing is free):",
  "1. cd project-management && npm run agent-task -- next   (your open work, then free pages in phase order). Take the first free page whose dependencies are merged.",
  "2. Build it with .claude/skills/build-page (or .agent/workflows/build-page.md; playbook docs/team/BUILD_A_PAGE.md). Everything on its DONE WHEN list, nothing partial: build every feature of the page, and the prerequisites it needs, in this run.",
  "3. Verify: pnpm sync:develop; (cd backend/marunthagam-api && ./mvnw verify); pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:hygiene && pnpm check:api && pnpm check:nav. Fix every failure; never skip or disable a test.",
  "4. Open ONE PR into develop with 'Hub tasks: #<BE> #<FE>', then npm run agent-task -- finish-page \"<route>\" \"what changed · PR link · how verified\".",
  "5. Do not sit idle on CI. Go to step 1 on a fresh branch from develop. Before each new page, check your open PRs (gh pr checks <n>): green and up to date → merge it (gh pr merge <n> --merge, self-merge gate below); red → fix it on its branch first; pending → leave it.",
  COMPLETE_BAR,
  "Rules:",
  SHARED_RULES,
  HARD_STOPS,
  "Finish each page with a result only (what you built, PR link, what is left). No questions.",
].join("\n");

export const MERGER_PROMPT = [
  "You are the Marunthagam reviewer-merger. Merge every open PR into develop that is ready and has all checks green (also any a builder AI has left open), then make the Hub agree. Only Nitheesh or Meyyarivu merge into main.",
  "Read AGENTS.md, then follow .claude/skills/review-merge (or .agent/workflows/review-merge.md).",
  "For each open PR into develop (gh pr list --base develop):",
  "1. Read the PR's DONE WHEN list and diff. Check AGENTS.md section 4: module boundaries, tenant isolation + cross-tenant test, stock as ledger, exact money, immutable posted documents, audit, four-layer validation, nothing hard-coded, docs updated, OpenAPI + api-client regenerated, no AI attribution.",
  "2. CI green and the branch up to date with develop (resolve conflicts on the branch, not on develop).",
  "3. Pass: merge it (the 'Hub on merge' workflow moves the cards and ticks BE / FE ready). Fail: comment the exact findings on the PR and the Hub card, leave it open, move on.",
  "4. A PR marked partial leaves its page open on purpose: never complete-page it.",
  "After the last PR: npm run agent-task -- phase <current phase>, run sync-features, and report what merged, what was sent back and why, and the new phase counts.",
  SHARED_RULES,
].join("\n");

export const CLOSER_PROMPT = [
  "You are the Marunthagam phase closer. Take the current phase to 'gate open': pages Completed, features Done, board cards Done, and the three tracks agreeing.",
  "Read AGENTS.md, then follow .claude/skills/close-phase (docs/team/PHASE_CLOSEOUT.md).",
  "1. cd project-management && npm run agent-task -- phase <current phase>. Sort what is left into: open pages (not started / started), cards Done but page not ticked, features whose pages are all Completed, features with no page, other board cards.",
  "2. Smallest fix first: sync-features and complete-page cost nothing (maintainers only; a partial page is never completed to make numbers green).",
  "3. Features waiting on a LATER-phase page: list that page and the features it holds. Either build that page next (build-page) or re-tag the feature to the page's phase in docs/product/FEATURES.md; say which and why in a Hub comment.",
  "4. Build what is truly missing with build-page / build-task, one page at a time.",
  "5. Re-run phase after each step and report counts. Stop when all three tracks are full or name the blocker and who unblocks it.",
  SHARED_RULES,
].join("\n");

export const AUDIT_PROMPT = [
  "You are the Marunthagam auditor. Compare what is promised with what is built and write the gap list. Change no code.",
  "Read AGENTS.md. Sources of truth: docs/product/FEATURES.md and PAGES.md (promised), the Hub (npm run agent-task -- phase <Pn> for every phase), the code on develop (built), docs/planning/CURRENT_STATE.md.",
  "1. For every phase P0..P8: pages, features, board counts, and every page whose cards are Done but which is not ticked.",
  "2. For each Completed page spot-check that it really exists: route in apps/web, endpoints in backend/marunthagam-api, migration, cross-tenant test, Playwright spec. List any page that is ticked but missing a layer.",
  "3. Run pnpm check:hardcode and pnpm check:hygiene; list every hard-coded business value found.",
  "4. Write docs/planning/AUDIT_<yyyy-mm-dd>.md: a table (area, promised, built, gap, owner, size) plus the ordered list of pages to build next. Comment the summary on the Hub gate card.",
  "Report facts only; mark anything you could not verify as unverified.",
].join("\n");

export const PROMPTS = [
  { key: "finish", title: "Finisher: complete EVERY page until the software is built", who: "Any developer's AI", text: FINISH_ALL_PROMPT },
  { key: "builder", title: "Builder: build pages until none are free", who: "Every developer's AI", text: BUILDER_PROMPT },
  { key: "merger", title: "Merger: review and merge ready PRs", who: "Nitheesh or Meyyarivu", text: MERGER_PROMPT },
  { key: "closer", title: "Closer: finish the current phase", who: "Nitheesh or Meyyarivu", text: CLOSER_PROMPT },
  { key: "audit", title: "Auditor: promised vs built, gap list", who: "Anyone, read-only", text: AUDIT_PROMPT },
] as const;

export const STEPS = [
  { n: 1, title: "Take", text: "Run the Builder prompt. It picks the next free page from the Hub, so two people never build the same thing." },
  { n: 2, title: "Build", text: "One page, end to end: SQL, backend, frontend, tests, docs, in one branch. Rules come from AGENTS.md; nothing is hard-coded." },
  { n: 3, title: "Open the PR", text: "One PR into develop with 'Hub tasks: #BE #FE', then finish-page. Start the next page while CI runs, then merge your PR yourself once every check is green." },
  { n: 4, title: "Merge", text: "Nitheesh or Meyyarivu review and merge. The merge ticks BE / FE ready and moves the cards to Done automatically." },
  { n: 5, title: "Close", text: "Run the Closer prompt: sync features, accept full pages, build what is missing, until the phase gate is open." },
] as const;

export const AFTER_PR = [
  "PR is into develop, titled as the brief printed, with 'Hub tasks: #BE #FE' and the DONE WHEN list ticked.",
  "finish-page ran (both cards are In review). Partial? You used --partial and wrote what is not built.",
  "CI is running: if it fails, fix it on your branch before taking new work; if it is green, leave it for the maintainers.",
  "Once every CI check is green and you self-reviewed, you merged it into develop yourself (gh pr merge <n> --merge, never --admin, never into main). You did not move any card to Done: the 'Hub on merge' workflow does the ticking.",
  "You started the next free page on a fresh branch from develop (npm run agent-task -- next).",
] as const;

/* ------------------------------------------------------- all pages view */

/** `builtOn` is set when the feature is listed on this page but is built on another page (one owner page per feature). */
export type PageFeature = { id: string; name: string; column: string; done: boolean; phase: string; builtOn?: { name: string; route: string; by: string | null } };
export type PageRow = {
  page: MapItem;
  phase: string;
  owner: string;
  status: "completed" | "partial" | "review" | "started" | "free";
  features: PageFeature[];
  open: PageFeature[];
};

/**
 * A merged `--partial` slice moves both cards to Done and clears the partial flag, but the page stays open. Cards Done and
 * the page not Completed therefore means "slice merged, page still open": show Partial, never Building.
 */
function mergedSliceOnly(page: ProductMap["pages"][number]): boolean {
  const cards = [page.tasks?.be, page.tasks?.fe].filter(Boolean);
  return cards.length > 0 && cards.every((t) => t?.column === "done");
}

/** Who took the page: the assignee of its Backend or Frontend card, once someone has started it. */
export const startedBy = (r: { page: { tasks?: Record<"be" | "fe", { assignee: string | null } | null> } }): string | null => r.page.tasks?.be?.assignee || r.page.tasks?.fe?.assignee || null;

/** Someone is actively building the page: the assignee of a Backend or Frontend card that is not Done yet. */
export const activeHolder = (r: { page: { tasks?: Record<"be" | "fe", { assignee: string | null; column: string } | null> } }): string | null => {
  for (const t of [r.page.tasks?.be, r.page.tasks?.fe]) if (t && t.column !== "done" && t.assignee) return t.assignee;
  return null;
};

/**
 * Every page of every phase in PAGES.md order, with its features (name and state) resolved from the product map.
 *
 * A feature may be listed on several pages (PTY-15 sits on both the supplier and the customer form). Two developers
 * must never build it twice, so every feature gets ONE owner page: the page somebody is already building, else the
 * first page that lists it in PAGES.md order. The other pages show it as "built on <owner>" and do not count it as
 * open work for their prompt.
 */
export function allPages(map: ProductMap): PageRow[] {
  const names = new Map(map.features.map((f) => [f.features[0]?.id ?? "", f.name] as [string, string]));
  // A feature has its own phase (FEATURES.md), which can differ from the phase of the page that delivers it.
  const phases = new Map(map.features.map((f) => [f.features[0]?.id ?? "", f.features[0]?.phase ?? ""] as [string, string]));
  const base = map.pages.map((page) => {
    const features: PageFeature[] = page.features.map((f) => ({ id: f.id, name: names.get(f.id) ?? f.id, column: f.column, done: f.column === "done", phase: phases.get(f.id) || f.phase || "" }));
    const cols = [page.tasks?.be?.column, page.tasks?.fe?.column];
    const status: PageRow["status"] = page.checked ? "completed" : page.partial || mergedSliceOnly(page) ? "partial" : cols.includes("review") ? "review" : page.tasks?.be || page.tasks?.fe ? "started" : "free";
    return { page, phase: String(page.meta.phase ?? ""), owner: [page.meta.backend, page.meta.frontend].filter(Boolean).join(" / ") || "No owner", status, features, open: [] as PageFeature[] } satisfies PageRow;
  });

  const ownerOf = new Map<string, PageRow>();
  for (const r of base) for (const f of r.features) {
    const cur = ownerOf.get(f.id);
    if (!cur || (!activeHolder(cur) && activeHolder(r))) ownerOf.set(f.id, r);
  }
  for (const r of base) {
    r.features = r.features.map((f) => {
      const o = ownerOf.get(f.id);
      return o && o !== r ? { ...f, builtOn: { name: o.page.name, route: o.page.route, by: activeHolder(o) } } : f;
    });
    r.open = r.features.filter((f) => !f.done && !f.builtOn);
  }
  return base;
}

function holderLine(r: PageRow, me?: string): string {
  const h = activeHolder(r);
  if (!h) return startedBy(r) ? ` Earlier work by ${startedBy(r)} was merged: continue from develop.` : " Nobody has started it yet.";
  if (me && h.toLowerCase() === me.toLowerCase()) return ` You (${h}) hold it: continue your own branch and cards, do not start over.`;
  return ` HELD BY ${h}: another developer is building this page right now. Do NOT start it, do not take its cards, do not branch for it. Stop and run npm run agent-task -- next to pick a free page instead.`;
}

/**
 * One prompt that completes EVERY feature of a page: the AI audits what exists, builds only the gap for all open
 * features in one branch and one PR, and decides alone (no questions). Whole-page work, so it uses start-page.
 */
export function pageAllFeaturesPrompt(r: PageRow, me?: string): string {
  const mobile = mobilePagePrompt(r, holderLine(r, me));
  if (mobile) return mobile;
  const list = r.features.map((f) => `- ${f.id} ${f.name}: ${f.done ? "already Done (verify, do not rebuild)" : f.builtOn ? `BUILT ON "${f.builtOn.name}" (${f.builtOn.route})${f.builtOn.by ? `, held by ${f.builtOn.by}` : ""}: do NOT build it here; if that page is merged reuse its code and only wire it into this page, otherwise skip it` : "BUILD / FINISH"}`).join("\n") || "- (no feature listed: read the page row in docs/product/PAGES.md and build what it describes)";
  const be = r.page.tasks?.be ? `BE #${r.page.tasks.be.number}` : "BE (created by start-page)";
  const fe = r.page.tasks?.fe ? `FE #${r.page.tasks.fe.number}` : "FE (created by start-page)";
  return [
    PREFLIGHT,
    `Complete the page "${r.page.name}" (${r.page.route}), phase ${r.phase}, with EVERY feature on it. Cards: ${be}, ${fe}. Owner: ${r.owner}.${holderLine(r, me)}`,
    "Features of this page (all must be finished and working when you are done):",
    list,
    "Follow docs/team/PAGE_RUNBOOK.md step by step (identity, take, audit, database, backend, frontend, tests, verify, PR, finish-page, wait for green, merge, confirm in the Hub, next page). Act as the developer whose HUB_AGENT_AS is set in project-management/.env.local; if it is missing, stop and say so.",
    "Read AGENTS.md, docs/team/BUILD_A_PAGE.md, docs/team/AI_BUILD_PROMPT.md, the page row in docs/product/PAGES.md and every FEATURES.md row above. Read the AGENTS.md of each folder you touch.",
    `1. cd project-management && npm run agent-task -- start-page "${r.page.route}" (takes the page; if you already hold it, continue on its branch). Then branch feature/<BE#>-<page-name> from origin/develop.`,
    "2. Audit first: what is already built for this page and each feature on develop (code, migrations, tests, merged PRs)? Build only the gap, in order: database (new Flyway file only if the data model changes; tenant_id, RLS, audit columns; update docs/database/DATA_MODEL.md) → backend (module api/web/service/domain/repository, Bean Validation, audit, idempotency for money or stock, cross-tenant tests, regenerate OpenAPI + packages/api-client) → frontend (the page's real screen, packages/ui, TanStack Query hooks, Zod forms, tokens only, keyboard operable, 1280 and 375 wide, light and dark, real API) → tests (unit for every rule, Playwright for the page, no skips) → docs (folder AGENTS.md, CURRENT_STATE.md).",
    "3. Verify and fix every failure: pnpm sync:develop; (cd backend/marunthagam-api && ./mvnw verify); pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:hygiene && pnpm check:api && pnpm check:nav.",
    `4. One PR into develop titled as the start-page brief prints, with "Hub tasks: #<BE> #<FE>" and the DONE WHEN list ticked. Then npm run agent-task -- finish-page "${r.page.route}" "what changed · PR link · how verified" (never add --partial: finish EVERY feature of the page in this run, including any prerequisite page, module or feature it needs, even from a later phase; --partial is only for a feature blocked by something outside the repo, and you must name it). Run finish-page BEFORE merging (the merge workflow only ticks cards that are In review). Start the next page while CI runs; when every check is green, merge your PR into develop yourself (self-merge gate; maintainers merge into main only).`,
    `5. About a minute after the merge run npm run agent-task -- page "${r.page.route}": a full page shows Completed with its features Done and then reads Implemented on Hub → Pages + prompts. If it does not after ~10 minutes, comment on the BE card with the PR link; never tick anything by hand.`,
    `STATE FIRST (one prompt covers the whole life of the page): run npm run agent-task -- page "${r.page.route}" and read the cards. (a) Not started or partly built → build it (steps 1 to 4). (b) Built and its PR merged but the page is not Completed yet → follow .claude/skills/accept-page/SKILL.md: check evidence per feature (real API, endpoints, migration, cross-tenant test, Playwright spec, no stubs, nothing hard-coded, DONE WHEN ticked), then npm run agent-task -- complete-page "${r.page.route}" and sync-features if HUB_AGENT_AS is Nitheesh or Meyyarivu, otherwise comment on the BE card with the evidence and '@nitheesh this can be accepted'; if anything is missing or the PR was partial, do not accept and do not stop at a report: build every missing part that can be built now in this run (ship-page steps), and if a missing part needs a page, module or feature that is not built (find it with npm run agent-task -- feature <ID>), take that prerequisite page first (ship-page), then come back to this page. Nothing is a legitimate wait: not a rule, not a sign-off, not a person. Decide the rule yourself from official sources, build it as configuration, record it, and finish. If other rows or features on the same route are still open, build them in this run too; a page is not accepted while any of its rows is open. Always leave the result on the BE card with npm run agent-task -- comment <BE card#> "..." (comment works on any card); if that fails, print the exact text in your reply. (c) Page shows Completed but a feature is still not Done, or the screen has an action that is disabled, hidden or missing (the Hub tick is not proof): this is NOT 'nothing left'. Compare each feature's FEATURES.md row and the page's DONE WHEN with the real code, then build every gap in this run exactly as in (a): prerequisite page, module or endpoint first (e.g. a posted sales return and credit note before 'cancel through credit note', the bill reprint page before 'reprint'), then this page, in one branch and one PR. Never reply with only an audit. (d) Completed with every feature Done and the code agreeing → say so in one line, then IMMEDIATELY run npm run agent-task -- next and build the next free page. Accepting or verifying a page is never the end of your run; never stop to report while a free page exists.`,
    COMPLETE_BAR,
    "When this page is done and its PR is open, do not stop: run npm run agent-task -- next and take the next free page the same way, until none is left.",
    RULES,
    AUTONOMY,
  ].join("\n");
}

/* ------------------------------------------------- release readiness */

/**
 * What "software complete" needs beyond the Hub reaching 100%. The Hub tracks what was built and merged; these gates
 * prove it works, is safe and can be run. Each item names who signs it off and the doc that defines it.
 */
export const RELEASE_GATES = [
  {
    title: "Real flows tested end to end",
    owner: "QA (Ashok, Prakalya)",
    doc: "docs/testing/TEST_STRATEGY.md",
    checks: ["Scenario tests for purchase, sale, return, transfer and adjustment pass: stock and money tie out exactly", "Golden test vectors pass in both Java and the TypeScript billing engine", "Playwright suite green on every page; no skipped or disabled tests"],
  },
  {
    title: "Security and tenant isolation",
    owner: "Tech lead",
    doc: "docs/security/SECURITY.md",
    checks: ["Every tenant endpoint has a passing cross-tenant test; RLS verified on every tenant table", "Threat model reviewed; dependency and image scans clean", "No secrets in git; roles checked by permission, never by name"],
  },
  {
    title: "Compliance sign-off",
    owner: "@prakalya",
    doc: "docs/compliance/RULES_TO_CONFIRM.md",
    checks: ["Every ⚠ rule confirmed or shipped OFF behind a tenant setting", "Researched answers in RESEARCHED_ANSWERS.md signed off (sheets in docs/compliance/signoff/)", "GST features prepare, validate and export only; no claim of direct filing"],
  },
  {
    title: "Offline billing and sync (desktop)",
    owner: "Desktop owner",
    doc: "docs/architecture/OFFLINE_SYNC.md",
    checks: ["Bill offline, reconnect, sync: no duplicate or lost document (idempotency keys)", "Conflicts resolve as documented; printers and barcode scanners work on a counter PC", "Auto-update tested from the previous version"],
  },
  {
    title: "Data and no hard-coding",
    owner: "Backend + QA",
    doc: "docs/architecture/VALIDATION_AND_BUSINESS_RULES.md",
    checks: ["pnpm check:hardcode and check:hygiene green on develop", "A real pharmacy's items, parties, opening stock and balances import and reconcile", "Backups restore into a clean database (tested, not assumed)"],
  },
  {
    title: "Deploy and operate",
    owner: "DevOps",
    doc: "docs/deployment/AZURE_DEPLOYMENT.md",
    checks: ["Staging mirrors production; release deploys and rolls back cleanly", "Monitoring, alerts and error tracking live; nightly stock reconciliation runs", "Load test at expected counter and wholesale volume"],
  },
  {
    title: "Pilot",
    owner: "Nitheesh + one pharmacy",
    doc: "docs/planning/PHASES.md",
    checks: ["One real shop bills for a week on the release candidate; every issue triaged", "Hub gate cards for P0 to P7 Done and the three tracks full", "Release notes written; support path agreed"],
  },
] as const;

/**
 * Open features per FEATURE phase (the number Build plan shows), each counted once. A page of phase P5 can hold P3
 * features, so "pages of phase P3" and "features of phase P3" are different lists; this is the second one.
 */
export function openFeaturesByPhase(rows: PageRow[]): Record<string, number> {
  const seen = new Map<string, string>();
  for (const r of rows) for (const f of r.features) if (!f.done && !seen.has(f.id)) seen.set(f.id, f.phase);
  const out: Record<string, number> = {};
  for (const ph of seen.values()) out[ph] = (out[ph] ?? 0) + 1;
  return out;
}

/**
 * Features that are not Done although every page that lists them is Implemented: the one case where a tick is owed
 * and nobody has to decide anything (same rule as sync-features). Each one is safe to close automatically.
 */
export function readyToClose(rows: PageRow[]): string[] {
  const pagesOf = new Map<string, PageRow[]>();
  for (const r of rows) for (const f of r.features) pagesOf.set(f.id, [...(pagesOf.get(f.id) ?? []), r]);
  const out: string[] = [];
  for (const [id, ps] of pagesOf) {
    const feat = ps[0].features.find((f) => f.id === id);
    if (feat && !feat.done && ps.every((r) => r.status === "completed")) out.push(id);
  }
  return out;
}
