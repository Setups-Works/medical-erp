/**
 * Board-wise views for `npm run agent-task` (docs/team/BUILD_A_PAGE.md "Pick by board, deliver by page"):
 *
 *   next            what I should build next: my open work, then every open page in phase order (any developer may
 *                   take any page that nobody holds yet), then my other board tasks
 *   phase [Pn]      a phase's progress: exit criteria, features done, pages completed, what is still open
 *   feature <ID>    where a feature lives: its card, the pages that list it and what is left before it ticks
 *
 * Read-only: nothing here writes to the hub. Work is still delivered page by page (start-page) or task by task
 * (start), so every agent tool (Claude Code, Codex, Antigravity, Cursor) uses the same commands.
 */
import { existsSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { Board, PageCheck, ProductItem, Task, User } from "../src/lib/models";

const REPO = join(process.cwd(), "..");
const readDoc = (rel: string) => (existsSync(join(REPO, rel)) ? readFileSync(join(REPO, rel), "utf8") : "");
export const PHASE_KEYS = ["P0", "P1", "P2", "P3", "P4", "P5", "P6", "P7", "P8"];
const OPEN = ["backlog", "todo", "in_progress", "review", "qa"];

type Me = { _id: unknown; name: string };
type PageLean = { group: string; name: string; route: string; featureIds: string[]; order: number; meta?: Record<string, string> | null };
type CheckLean = { key: string; done?: boolean; be?: { done?: boolean }; fe?: { done?: boolean }; qa?: { done?: boolean }; beTask?: unknown; feTask?: unknown };
type TaskLean = { number: number; title: string; column: string; phase?: string; rank?: number; labels?: string[]; sourceKey?: string; featureId?: string; assignees?: unknown[]; priority?: string };

const key = (p: { group: string; name: string }) => `${p.group}|${p.name}`;
const first = (name: string) => name.split(" ")[0].toLowerCase();
const normPhase = (p: string) => {
  const k = p.trim().toUpperCase();
  return PHASE_KEYS.includes(k) ? k : PHASE_KEYS.includes(`P${k}`) ? `P${k}` : "";
};

/** FEATURES.md row (cells joined) per feature ID, and whether the row carries a ⚠ (rule not confirmed yet). */
export function featureIndex() {
  const rows = new Map<string, { text: string; warn: boolean; phase: string }>();
  for (const line of readDoc("docs/product/FEATURES.md").split("\n")) {
    const m = /^\|\s*([A-Z]{2,4}-\d+)\s*\|/.exec(line);
    if (!m) continue;
    const cells = line.split("|").slice(2, -1).map((c) => c.trim());
    rows.set(m[1], { text: cells[0] ?? "", warn: line.includes("⚠"), phase: cells.find((c) => /^P\d$/.test(c)) ?? "" });
  }
  return rows;
}

/** "Exit:" / "Exit criteria:" line of the phase's section in PHASES.md. */
function exitCriteria(phase: string) {
  const lines = readDoc("docs/planning/PHASES.md").split("\n");
  const start = lines.findIndex((l) => l.startsWith(`## ${phase} `));
  if (start < 0) return "";
  for (const l of lines.slice(start + 1)) {
    if (l.startsWith("## ")) break;
    if (/^\*\*Exit/.test(l)) return l.replace(/\*\*/g, "").replace(/^Exit( criteria)?:\s*/, "");
  }
  return "";
}

async function loadAll() {
  const pages = (await ProductItem.find({ kind: "page" }).sort({ order: 1 }).lean()) as unknown as PageLean[];
  const checks = new Map(((await PageCheck.find({}).lean()) as unknown as CheckLean[]).map((c) => [c.key, c]));
  const features = (await Task.find({ sourceKey: /^feature:/, archived: false }).select("number title column phase featureId").lean()) as unknown as TaskLean[];
  return { pages, checks, features };
}

/** The first phase that still has an open feature card (the one the team is in now). */
export async function phaseNow() {
  return currentPhase((await Task.find({ sourceKey: /^feature:/, archived: false }).select("column phase").lean()) as unknown as TaskLean[]);
}

async function currentPhase(features: TaskLean[]) {
  for (const p of PHASE_KEYS) if (features.some((f) => f.phase === p && f.column !== "done")) return p;
  return PHASE_KEYS[PHASE_KEYS.length - 1];
}

function pageState(c: CheckLean | undefined) {
  if (c?.done) return "Completed";
  const ticks = [c?.be?.done && "BE ready", c?.fe?.done && "FE ready"].filter(Boolean);
  if (ticks.length) return ticks.join(" · ");
  if (c?.beTask || c?.feTask) return "started";
  return "not started";
}

/**
 * The phase a page is built in now: the current phase, or the phase of its earliest feature if that is later.
 * Features after it are a later slice (finish-page --partial).
 */
export function buildPhase(featureIds: string[], idx: ReturnType<typeof featureIndex>, now: string) {
  const earliest = Math.min(...featureIds.map((f) => PHASE_KEYS.indexOf(idx.get(f)?.phase ?? "")).filter((i) => i >= 0));
  return PHASE_KEYS[Math.max(PHASE_KEYS.indexOf(now), Number.isFinite(earliest) ? earliest : 0)];
}

/** Features on a page that belong to a later phase than the one it is built in now, or carry an unconfirmed rule. */
function pageNotes(p: PageLean, idx: ReturnType<typeof featureIndex>, now: string) {
  const phase = buildPhase(p.featureIds, idx, now);
  const later = p.featureIds.filter((f) => {
    const fp = idx.get(f)?.phase ?? "";
    return fp && PHASE_KEYS.indexOf(fp) > PHASE_KEYS.indexOf(phase);
  });
  const warn = p.featureIds.filter((f) => idx.get(f)?.warn);
  const out: string[] = [];
  if (warn.length) out.push(`⚠ unconfirmed rule: ${warn.join(", ")} (ask @prakalya before building these parts)`);
  if (later.length) out.push(`later-phase features on this page: ${later.join(", ")} (build the ${phase} slice; finish-page --partial until they are in)`);
  return out;
}

/** Who holds each started, not-completed page: the assignee of its open BE (else FE) card. */
async function pageHolders(checks: Map<string, CheckLean>) {
  const ids = [...checks.values()].filter((c) => !c.done).flatMap((c) => [c.beTask, c.feTask]).filter(Boolean);
  const tasks = (await Task.find({ _id: { $in: ids }, archived: false, column: { $ne: "done" } }).select("_id assignees").lean()) as unknown as { _id: unknown; assignees: unknown[] }[];
  const users = new Map(((await User.find({}).select("name").lean()) as unknown as { _id: unknown; name: string }[]).map((u) => [String(u._id), u.name]));
  const byTask = new Map(tasks.map((t) => [String(t._id), t.assignees.length ? users.get(String(t.assignees[0])) : undefined]));
  const out = new Map<string, string>();
  for (const c of checks.values()) {
    const who = byTask.get(String(c.beTask)) ?? byTask.get(String(c.feTask));
    if (!c.done && who) out.set(c.key, who);
  }
  return out;
}

const short = (title: string, max = 100) => (title.length > max ? `${title.slice(0, max - 1)}…` : title);
const owners = (p: PageLean) => `BE ${p.meta?.backend || "—"} · FE ${p.meta?.frontend || "—"}`;
const ownsPage = (p: PageLean, me: Me) => [p.meta?.backend, p.meta?.frontend].some((o) => o && first(o) === first(me.name));

// ---------------------------------------------------------------- next

export async function printNext(me: Me, phaseArg?: string) {
  const { pages, checks, features } = await loadAll();
  const idx = featureIndex();
  const phase = normPhase(phaseArg ?? "") || (await currentPhase(features));
  const mine = (await Task.find({ assignees: me._id, archived: false, column: { $in: OPEN } })
    .select("number title column phase rank labels sourceKey priority")
    .sort({ rank: 1, number: 1 })
    .lean()) as unknown as TaskLean[];

  const out = [`NEXT for ${me.name} · phase ${phase} (${(exitCriteria(phase) || "see docs/planning/PHASES.md").slice(0, 160)})`, ""];

  const active = mine.filter((t) => ["in_progress", "review", "qa"].includes(t.column));
  out.push("1. FINISH FIRST (your open work)");
  if (!active.length) out.push("   nothing in progress");
  for (const t of active) out.push(`   #${t.number} ${short(t.title)}  [${t.column === "in_progress" ? "In progress" : t.column === "review" ? "In review: waiting for Nitheesh" : "QA"}]`);

  // Pages: any developer takes any open page, first come first served, in phase order (P1 before P2, then the
  // order of PAGES.md). A page is held by whoever's name is on its open BE / FE card.
  const holder = await pageHolders(checks);
  const open = pages
    .filter((p) => !checks.get(key(p))?.done && PHASE_KEYS.indexOf(p.meta?.phase ?? "") >= PHASE_KEYS.indexOf(phase))
    .sort((a, b) => PHASE_KEYS.indexOf(a.meta?.phase ?? "") - PHASE_KEYS.indexOf(b.meta?.phase ?? "") || a.order - b.order);
  const free = open.filter((p) => !holder.get(key(p)));
  const mineOpen = open.filter((p) => holder.get(key(p)) && first(holder.get(key(p))!) === first(me.name));
  out.push("", "2. PAGES (anyone takes any free page, in phase order: npm run agent-task -- start-page \"<route>\")");
  for (const p of mineOpen) out.push(`   yours  ${p.name}  ${p.route}  · ${p.meta?.phase} · ${pageState(checks.get(key(p)))}: finish this first`);
  const pick = free.filter((p) => p.meta?.phase === free[0]?.meta?.phase).slice(0, 8);
  if (!pick.length) out.push("   no free page left from this phase on");
  else if (pick[0].meta?.phase !== phase) out.push(`   no free ${phase} page left: these are ${pick[0].meta?.phase} pages (check the ${phase} gate and foundation tasks first)`);
  for (const [i, p] of pick.entries()) {
    out.push(`   ${i === 0 ? "NEXT →" : "      "} ${p.name}  ${p.route}  · ${p.meta?.phase} · ${p.featureIds.join(", ") || "no features"}${ownsPage(p, me) ? " · listed for you" : ""}`);
    for (const n of pageNotes(p, idx, phase)) out.push(`         ${n}`);
  }
  const taken = open.filter((p) => p.meta?.phase === phase && holder.get(key(p)) && !mineOpen.includes(p));
  if (taken.length) out.push(`   taken in ${phase}: ${taken.slice(0, 8).map((p) => `${p.route} (${holder.get(key(p))})`).join(", ")}${taken.length > 8 ? " …" : ""}`);
  out.push(`   ${free.length} free page(s) left from ${phase} on.`);

  // Board tasks that aren't page cards or feature cards: shared foundations, plans, runbooks, compliance work.
  const other = mine.filter((t) => ["backlog", "todo"].includes(t.column) && t.phase === phase && !/^(page|feature):/.test(t.sourceKey ?? ""));
  const foundation = other.filter((t) => t.labels?.includes("foundation"));
  const rest = other.filter((t) => !t.labels?.includes("foundation"));
  out.push("", `3. YOUR OTHER ${phase} TASKS (npm run agent-task -- start <n>; build with the build-task playbook)`);
  if (!other.length) out.push("   none");
  for (const t of [...foundation, ...rest].slice(0, 10)) out.push(`   #${t.number} ${short(t.title)}${t.labels?.includes("foundation") ? "  [foundation: do before the pages that need it]" : ""}`);
  if (other.length > 10) out.push(`   … and ${other.length - 10} more (Hub → board ${phase})`);

  out.push("", "Take the NEXT → page (or a foundation task it needs first). One page per PR; finish with finish-page; the merge ticks the page, its features and the cards.");
  console.log(out.join("\n"));
}

// ---------------------------------------------------------------- phase

export async function printPhase(phaseArg?: string) {
  const { pages, checks, features } = await loadAll();
  const idx = featureIndex();
  const phase = normPhase(phaseArg ?? "") || (await currentPhase(features));
  const board = await Board.findOne({ kind: "phase", phase }).lean();
  const ph = pages.filter((p) => p.meta?.phase === phase);
  const done = ph.filter((p) => checks.get(key(p))?.done);
  const fs = features.filter((f) => f.phase === phase);
  const fdone = fs.filter((f) => f.column === "done");
  const gate = (await Task.find({ sourceKey: /^gate:/, phase, archived: false }).select("number title column").lean()) as unknown as TaskLean[];

  const out = [
    `PHASE ${board?.name ?? phase}`,
    `Exit: ${exitCriteria(phase) || "(no exit line in docs/planning/PHASES.md)"}`,
    "",
    `Features: ${fdone.length}/${fs.length} Done · Pages: ${done.length}/${ph.length} Completed${gate.length ? ` · Gate: ${gate.map((g) => `#${g.number} ${g.column}`).join(", ")}` : ""}`,
    "",
    "OPEN PAGES (by owner)",
  ];
  const open = ph.filter((p) => !checks.get(key(p))?.done);
  const byOwner = new Map<string, PageLean[]>();
  for (const p of open) {
    const o = p.meta?.backend || p.meta?.frontend || "no owner";
    byOwner.set(o, [...(byOwner.get(o) ?? []), p]);
  }
  for (const [o, list] of [...byOwner.entries()].sort()) {
    out.push(`  ${o} (${list.length})`);
    for (const p of list) {
      out.push(`    ${p.name}  ${p.route}  · ${pageState(checks.get(key(p)))} · ${owners(p)}`);
      for (const n of pageNotes(p, idx, phase)) out.push(`      ${n}`);
    }
  }
  if (!open.length) out.push("  none: every page of this phase is Completed");

  // Cards Done but the page was never ticked: the merge closed the cards, yet BE / FE ready and the features stay open.
  // Often a deliberate partial slice, so this only lists them; a human decides (complete-page) after checking the scope.
  const cardIds = open.flatMap((p) => [checks.get(key(p))?.beTask, checks.get(key(p))?.feTask]).filter(Boolean);
  const cards = (await Task.find({ _id: { $in: cardIds }, archived: false }).select("number column").lean()) as unknown as { _id: unknown; number: number; column: string }[];
  const cardOf = new Map(cards.map((c) => [String(c._id), c]));
  const unticked = open.filter((p) => {
    const c = checks.get(key(p));
    const be = c?.beTask ? cardOf.get(String(c.beTask)) : undefined;
    const fe = c?.feTask ? cardOf.get(String(c.feTask)) : undefined;
    return be?.column === "done" && fe?.column === "done";
  });
  if (unticked.length) {
    out.push("", `NEEDS ATTENTION: CARDS DONE, PAGE NOT TICKED (${unticked.length})`);
    for (const p of unticked) out.push(`  ${p.name}  ${p.route}  · if it is fully built: complete-page "${p.route}"; if it was a partial slice, leave it open`);
  }

  const openFeatures = fs.filter((f) => f.column !== "done");
  if (openFeatures.length) {
    out.push("", `OPEN FEATURES (${openFeatures.length})`);
    for (const f of openFeatures.slice(0, 25)) {
      const ps = pages.filter((p) => f.featureId && p.featureIds.includes(f.featureId));
      const left = ps.filter((p) => !checks.get(key(p))?.done);
      const why = !ps.length ? "no page lists it" : left.length ? `waiting on ${left.map((p) => p.route).join(", ")}` : "all its pages Completed: run sync-features or close by hand";
      out.push(`  #${f.number} ${f.title.slice(0, 70)} · ${f.column} · ${why}`);
    }
    if (openFeatures.length > 25) out.push(`  … and ${openFeatures.length - 25} more (npm run agent-task -- feature <ID>)`);
  }

  // Feature cards of this phase that no page lists: they need a page or a task, or they will never tick.
  const listed = new Set(pages.flatMap((p) => p.featureIds));
  const orphan = fs.filter((f) => f.column !== "done" && f.featureId && !listed.has(f.featureId));
  if (orphan.length) {
    out.push("", "FEATURES WITH NO PAGE (they never tick by complete-page; give them a page or close them by hand)");
    for (const f of orphan) out.push(`  #${f.number} ${f.title}`);
  }
  const warned = fs.filter((f) => f.column !== "done" && f.featureId && idx.get(f.featureId)?.warn);
  if (warned.length) out.push("", `⚠ Unconfirmed rules in ${phase}: ${warned.map((f) => f.featureId).join(", ")} (docs/compliance/RULES_TO_CONFIRM.md)`);
  console.log(out.join("\n"));
}

// ---------------------------------------------------------------- feature

export async function printFeature(idArg: string) {
  const id = idArg.trim().toUpperCase();
  const { pages, checks } = await loadAll();
  const row = featureIndex().get(id);
  const card = (await Task.findOne({ sourceKey: `feature:${id}`, archived: false }).select("number title column phase").lean()) as unknown as TaskLean | null;
  const on = pages.filter((p) => p.featureIds.includes(id));
  const left = on.filter((p) => !checks.get(key(p))?.done);
  const out = [
    `FEATURE ${id}${row?.warn ? "  ⚠ rule not confirmed yet" : ""}`,
    `  ${row?.text ?? "(not in docs/product/FEATURES.md)"}`,
    `  Card: ${card ? `#${card.number} · ${card.phase || "—"} · ${card.column}` : "none on the hub"}`,
    "",
    `PAGES (${on.length}; the card moves to Done when all are Completed)`,
    ...(on.length ? on.map((p) => `  ${checks.get(key(p))?.done ? "✓" : "·"} ${p.name}  ${p.route}  · ${p.meta?.phase ?? "—"} · ${pageState(checks.get(key(p)))} · ${owners(p)}`) : ["  none: this feature never ticks from pages; give it a page or close it by hand"]),
    "",
    left.length ? `Left: ${left.map((p) => p.route).join(", ")}` : on.length ? "All pages Completed." : "",
  ];
  console.log(out.join("\n"));
}
