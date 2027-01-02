/**
 * Lets a developer's AI agent work a Marunthagam Hub task by its number (#123), the same way a person would in the UI.
 * The workflow is in docs/team/AGENT_TASK_WORKFLOW.md.
 *
 *   npm run agent-task -- show    <n>
 *   npm run agent-task -- start   <n>
 *   npm run agent-task -- check   <n> <item…|all>      (1-based checklist numbers)
 *   npm run agent-task -- comment <n> "<text>"
 *   npm run agent-task -- review  <n> "<summary + PR link>" [--allow-open]
 *   npm run agent-task -- page       "<page name or route>"   (read-only brief: docs to read, features, tasks)
 *   npm run agent-task -- start-page "<page name or route>"   (take any free page: BE + FE cards, In progress, + brief)
 *   npm run agent-task -- finish-page "<page>" "<summary + PR link>" [--partial]
 *                                       (page built: tick both checklists, both cards → In review, Nitheesh notified)
 *   npm run agent-task -- merged <task#…> --pr <url>  (run by CI when a PR is merged, as Nitheesh: a page card →
 *                                       BE + FE ready, cards Done, page Completed, features → Done; any other task → Done)
 *   npm run agent-task -- complete-page "<page name or route>" (Nitheesh or Meyyarivu, by hand: same as `merged` for a page)
 *   npm run agent-task -- sync-features                       (Nitheesh or Meyyarivu: every feature whose pages are all
 *                                                               Completed → Done; safe to re-run)
 *   npm run agent-task -- next [Pn]          (board-wise: my open work, my pages and my other tasks in the phase)
 *   npm run agent-task -- phase [Pn]         (phase progress: exit criteria, features, pages, what is still open)
 *   npm run agent-task -- mobile             (mobile app: foundation and screens in build order, who holds what, NEXT)
 *   npm run agent-task -- mobile <MF-01|screen>  (brief of one foundation part or screen; works without the database)
 *   npm run agent-task -- feature <ID>       (where a feature lives and what is left before it ticks)
 *
 * Acts as the hub user named in HUB_AGENT_AS (first name or email) in .env.local.
 * There is deliberately no "done" for a single task: work reaches Done only when Nitheesh merges its PR (`merged`, run by
 * .github/workflows/hub-on-merge.yml) or by anyone on the team by hand once the PR is merged.
 * Writes go straight to MongoDB; open hub tabs update live through the change stream (src/lib/realtime.ts).
 */
import { execSync } from "node:child_process";
import { existsSync, readFileSync, readdirSync } from "node:fs";
import { join } from "node:path";
import mongoose from "mongoose";
import { findMentions, logActivity, notify } from "../src/lib/actions";
import { Board, Comment, PageCheck, Task, User } from "../src/lib/models";
import { completeIfBuilt, syncFeatures } from "../src/lib/feature-sync";
import { changeGap, gapStates } from "../src/lib/gap-state";
import { MOBILE, MOBILE_READ, MOBILE_VERIFY, isFoundationCard, isMobileRoute, mobileScreen } from "../src/lib/mobile";
import { GAPS } from "../src/lib/not-built";
import { PageTakenError, ensurePageTasks, findPages, pageKey, pageTasks } from "../src/lib/page-tasks";
import { PHASE_KEYS, buildPhase, featureIndex, phaseNow, printFeature, printNext, printPhase } from "./board-commands";

for (const f of [".env.local", ".env"]) {
  try {
    process.loadEnvFile(f);
  } catch {
    /* file is optional */
  }
}

const REVIEWER = "nitheesh"; // first name of the person who is @-mentioned when work is ready for review
const STARTABLE = ["backlog", "todo", "in_progress"];

class Stop extends Error {}
const stop = (msg: string): never => {
  throw new Stop(msg);
};

const findTask = (number: number) => Task.findOne({ number }).exec();
type TaskDoc = NonNullable<Awaited<ReturnType<typeof findTask>>>;
type UserLean = { _id: mongoose.Types.ObjectId; name: string; email: string };

async function actor(): Promise<UserLean> {
  const who = process.env.HUB_AGENT_AS?.trim();
  if (!who) stop("Set HUB_AGENT_AS in .env.local to your hub first name or email (the agent acts as you).");
  const users = (await User.find({ active: true }).select("name email").lean()) as UserLean[];
  const me = users.find((u) => u.email.toLowerCase() === who!.toLowerCase() || u.name.split(" ")[0].toLowerCase() === who!.toLowerCase());
  return me ?? stop(`No active hub user matches HUB_AGENT_AS="${who}".`);
}

async function load(arg: string | undefined): Promise<TaskDoc> {
  const n = Number(String(arg ?? "").replace(/^#/, ""));
  if (!Number.isInteger(n) || n <= 0) stop("Give the task number, e.g. 449 or #449.");
  const t = await findTask(n);
  if (!t || t.archived) stop(`Task #${n} doesn’t exist (or is archived).`);
  return t!;
}

async function columnName(t: TaskDoc, key: string) {
  const board = await Board.findById(t.boardId).lean();
  return board?.columns.find((c) => c.key === key)?.name ?? key;
}

const tag = (t: TaskDoc) => `#${t.number} ${t.title}`;

// Anyone on the team may start, check, review and tick any card: assignment is no longer a gate (the card's
// assignees are shown for information only), so a page can be finished by whoever holds the branch.
function mustOwn(_t: TaskDoc, _me: UserLean) {}

async function move(t: TaskDoc, me: UserLean, to: string) {
  const from = t.column;
  if (from === to) return;
  const board = await Board.findById(t.boardId).lean();
  const col = board?.columns.find((c) => c.key === to) ?? stop(`This board has no "${to}" column.`);
  if (col.wipLimit) {
    const busy = await Task.countDocuments({ boardId: t.boardId, column: to, archived: false });
    if (busy >= col.wipLimit) console.warn(`Note: "${col.name}" already holds ${busy} tasks (limit ${col.wipLimit}).`);
  }
  // Put it at the bottom of the target column, like a drag in the UI.
  const last = await Task.findOne({ boardId: t.boardId, column: to }).sort({ order: -1 }).select("order").lean();
  t.set({ column: to, order: (last?.order ?? 0) + 10 });
  await t.save();
  await logActivity({ boardId: String(t.boardId), taskId: String(t._id), actor: String(me._id), action: "moved", detail: `${tag(t)}: ${await columnName(t, from)} → ${col.name}` });
}

async function addComment(t: TaskDoc, me: UserLean, text: string) {
  const body = text.trim();
  if (!body) stop("Write the comment text in quotes.");
  if (body.length > 5000) stop("Comments are limited to 5000 characters.");
  const boardId = String(t.boardId);
  const taskId = String(t._id);
  const uid = String(me._id);
  const mentions = await findMentions(body);
  await Comment.create({ targetType: "task", targetId: t._id, boardId: t.boardId, author: me._id, body, mentions });
  t.commentCount = (t.commentCount ?? 0) + 1;
  await t.save();
  await logActivity({ boardId, taskId, actor: uid, action: "commented", detail: `${tag(t)}: ${body.slice(0, 120)}` });
  await notify({ users: mentions, actor: uid, type: "mentioned", text: `${me.name} mentioned you on ${tag(t)}`, boardId, taskId });
  const others = t.assignees.map(String).filter((u) => !mentions.includes(u));
  await notify({ users: others, actor: uid, type: "commented", text: `${me.name} commented on ${tag(t)}`, boardId, taskId });
}

async function show(t: TaskDoc) {
  const names = (await User.find({ _id: { $in: t.assignees } }).select("name").lean()).map((u) => u.name);
  const out = [
    `${tag(t)}`,
    `Column: ${await columnName(t, t.column)} · Phase: ${t.phase || "—"} · Priority: ${t.priority} · Feature: ${t.featureId || "—"}`,
    `Assignees: ${names.join(", ") || "nobody"}`,
    "",
    t.description || "(no description)",
    "",
    "Checklist:",
    ...(t.checklist.length ? t.checklist.map((c, i) => `  ${i + 1}. [${c.done ? "x" : " "}] ${c.text}`) : ["  (none)"]),
  ];
  const comments = await Comment.find({ targetType: "task", targetId: t._id }).sort({ createdAt: 1 }).populate<{ author: { name: string } }>("author", "name").lean();
  if (comments.length) {
    out.push("", "Comments:");
    for (const c of comments) out.push(`  - ${c.author?.name ?? "?"} (${c.createdAt.toISOString().slice(0, 16).replace("T", " ")}): ${c.body}`);
  }
  console.log(out.join("\n"));
}

// ---------- Page-wise work (docs/team/BUILD_A_PAGE.md) ----------

const REPO = join(process.cwd(), "..");
const readDoc = (rel: string) => (existsSync(join(REPO, rel)) ? readFileSync(join(REPO, rel), "utf8") : "");

const VALIDATION_CATALOGUE = "docs/business-requirements/frs/FRS-validation-catalogue.md";
const VERIFY = "cd backend/marunthagam-api && ./mvnw verify  ·  pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:api && pnpm check:nav";

/** The page's definition of done: one line per feature, then the layers every page needs. */
function doneWhen(ids: string[], route: string) {
  const idx = featureIndex();
  return [
    ...ids.map((i) => `  [ ] ${i}  ${(idx.get(i)?.text ?? "(not in FEATURES.md)").slice(0, 110)}${idx.get(i)?.warn ? "  ⚠ rule not confirmed: ask @prakalya, don't build this part" : ""}`),
    "  [ ] Validation: each field rule of this page in Zod (packages/validation) + Bean Validation + DB constraint, same messages",
    "  [ ] Backend: endpoints, audit, Problem Details, integration test + cross-tenant test, OpenAPI + api-client regenerated",
    `  [ ] Frontend: ${route} on the real API, keyboard, 1280 / 375 px, Light / Dark; placeholder replaced; nav entry if new`,
    "  [ ] Docs: DATA_MODEL.md (schema), folder AGENTS.md, docs/planning/CURRENT_STATE.md",
    "  [ ] All checks green (step 5)",
  ];
}

/** FEATURES.md rows for the given IDs, with the section header (it names the backend module). */
function featureRows(ids: string[]) {
  const out: string[] = [];
  let section = "";
  for (const line of readDoc("docs/product/FEATURES.md").split("\n")) {
    if (line.startsWith("## ") || line.startsWith("### ")) section = line.replace(/^#+\s*/, "");
    const id = ids.find((i) => line.startsWith(`| ${i} `));
    if (id) out.push(`  ${id}  [${section}]\n      ${line.split("|").slice(2, -1).map((c) => c.trim()).join(" | ")}`);
  }
  return out;
}

/** Backend modules named in the FEATURES.md section headers of the page's features. */
function modulesFor(ids: string[]) {
  const mods = new Set<string>();
  for (const row of featureRows(ids)) for (const m of row.match(/`([a-z]+)`/g) ?? []) mods.add(m.replace(/`/g, ""));
  return [...mods].filter((m) => existsSync(join(REPO, "backend/marunthagam-api/src/main/java/com/setupsworks/marunthagam/modules", m)));
}

/** Other docs that mention the page's route or features (specs like ONBOARDING.md, MASTER_FIELDS.md). */
function relatedDocs(route: string, ids: string[]) {
  const skip = ["docs/product/PAGES.md", "docs/product/FEATURES.md"];
  const dirs = ["docs/product", "docs/architecture", "docs/design", "docs/compliance", "docs/workflows", "docs/business-requirements"];
  const hits: string[] = [];
  const base = route.split("[")[0].split("?")[0].replace(/\/$/, "");
  for (const d of dirs) {
    if (!existsSync(join(REPO, d))) continue;
    // Recursive: specs live in sub-folders too (business-requirements/frs, user-stories, uat). Templates are not specs.
    for (const f of readdirSync(join(REPO, d), { recursive: true }) as string[]) {
      const rel = `${d}/${f}`;
      if (!f.endsWith(".md") || skip.includes(rel) || rel.includes("/templates/")) continue;
      const txt = readDoc(rel);
      if ((base.length > 1 && txt.includes(`\`${base}`)) || ids.some((i) => txt.includes(i))) hits.push(rel);
    }
  }
  return hits;
}

/** What exists already: the web screen (or placeholder) and backend controllers serving the route's first segment. */
function existingCode(route: string) {
  const out: string[] = [];
  const segs = route.split("?")[0].split("/").filter(Boolean);
  for (const g of ["", "(auth)", "(app)"]) {
    const file = join("apps/web/src/app", g, ...segs, "page.tsx");
    if (!existsSync(join(REPO, file))) continue;
    const placeholder = /LaterStep|Placeholder/.test(readDoc(file));
    out.push(`  web: ${file}${placeholder ? "  (placeholder only, build the real screen)" : ""}`);
  }
  if (!out.length) out.push("  web: no screen yet (create it under apps/web/src/app/...)");
  const modsRoot = "backend/marunthagam-api/src/main/java/com/setupsworks/marunthagam/modules";
  const seg = segs[0] ?? "";
  for (const m of existsSync(join(REPO, modsRoot)) ? readdirSync(join(REPO, modsRoot)) : []) {
    const web = join(modsRoot, m, "web");
    if (!existsSync(join(REPO, web))) continue;
    for (const f of readdirSync(join(REPO, web))) {
      if (seg && readDoc(join(web, f)).includes(`"/api/v1/${seg}`)) out.push(`  backend: ${web}/${f}  (module ${m})`);
    }
  }
  return out;
}

async function pageBrief(query: string) {
  const found = await findPages(query);
  if (!found.length) stop(`No page matches "${query}". See docs/product/PAGES.md or Hub → Pages.`);
  if (found.length > 1) stop(`"${query}" matches ${found.length} pages; be more specific (use the route):\n  ${found.slice(0, 15).map((p) => `${p.name}  ${p.route}  (${p.group})`).join("\n  ")}`);
  return found[0];
}

/** What a phone screen must show and do, and the endpoints it uses (docs/mobile/screens.json). */
function screenFacts(route: string) {
  const s = mobileScreen(route);
  if (!s) return ["  (not in docs/mobile/screens.json)"];
  return [
    `SHOWS\n${s.shows.map((x) => `  - ${x}`).join("\n")}`,
    `DOES\n${s.does.map((x) => `  - ${x}`).join("\n")}`,
    `PERMISSIONS  ${s.permissions.join(", ") || "signed in"}`,
    `ENDPOINTS (all exist)\n${s.api.map((x) => `  ${x}`).join("\n")}`,
    `SAME WORK ON THE WEB  ${s.web}`,
    `WITHOUT A CONNECTION  ${s.offline}`,
    `NOT ON THE PHONE      ${s.notOnPhone}`,
    `MOCK-UP  project-management/public/mobile/${s.key}.webp`,
  ];
}

const mobileRead = (extra: string[] = []) => ["READ BEFORE CODING (in this order)", ...[...MOBILE_READ, ...extra].map((d) => `  ${d}`)];

/** The brief of a phone screen: same cards, PR and finish-page as a web page, different docs, folder and checks. */
async function printMobileBrief(p: Awaited<ReturnType<typeof pageBrief>>) {
  const tasks = await pageTasks(p);
  const be = tasks.be?.number ?? "<BE#>";
  const fe = tasks.fe?.number ?? "<FE#>";
  const s = mobileScreen(p.route);
  console.log(
    [
      `SCREEN  ${p.name}  ${p.route}   (apps/mobile, stage ${s?.stage ?? "?"})`,
      `        ${p.notes}`,
      `        Hub tasks: BE #${be} · FE #${fe}`,
      "",
      ...screenFacts(p.route),
      "",
      ...mobileRead(["docs/mobile/SCREENS.md   (this screen's section)"]),
      "",
      "DONE WHEN (the PR description repeats this list with each line ticked)",
      ...p.featureIds.map((i) => `  [ ] ${i}  ${(featureIndex().get(i)?.text ?? "").slice(0, 110)}`),
      "  [ ] Everything under SHOWS and DOES works on the real API, with loading, empty, error, no permission and no connection",
      "  [ ] Matches the mock-up, light and dark, small and large phone, large text, screen reader names",
      "  [ ] Backend gap (only if an endpoint was missing): cross-tenant test, OpenAPI + api-client regenerated",
      "  [ ] Unit test per rule, component test, one Maestro flow",
      "  [ ] apps/mobile/AGENTS.md and docs/planning/CURRENT_STATE.md updated",
      "",
      "DO",
      `  1. git fetch origin && git switch -c feature/${be}-mobile-${s?.key ?? "screen"} origin/develop`,
      "  2. Build it: docs/mobile/BUILD_A_SCREEN.md",
      `  3. ${MOBILE_VERIFY}`,
      `  4. One PR into develop, titled exactly:  ${prTitle(p, be, fe)}`,
      `     with the line "Hub tasks: #${be} #${fe}", DONE WHEN ticked, screenshots light + dark, no AI attribution`,
      `  5. npm run agent-task -- finish-page "${p.route}" "what changed · PR link · how verified"`,
    ].join("\n"),
  );
}

/** `mobile`: the plan in build order with live state. `mobile <id|screen>`: one brief. Read-only. */
async function printMobile(query: string, live: boolean) {
  const cards = live ? await Task.find({ phase: MOBILE.phase, archived: false }).select("number title column assignees").lean() : [];
  const names = new Map(live ? (await User.find({}).select("name").lean()).map((u) => [String(u._id), u.name] as const) : []);
  const cardOf = (id: string) => cards.find((t) => isFoundationCard(t.title, id));
  const q = query.trim().toLowerCase();

  const f = MOBILE.foundation.find((x) => x.id.toLowerCase() === q);
  if (f) {
    const n = cardOf(f.id)?.number ?? "<card#>";
    return console.log(
      [
        `FOUNDATION  ${f.id}  ${f.title}   (Hub card #${n})`,
        `            ${f.why}`,
        `NEEDS  ${f.needs.map((x) => `${x} (${cardOf(x)?.column ?? "state unknown"})`).join(", ") || "nothing"}`,
        "",
        "BUILD",
        ...f.build.map((x) => `  - ${x}`),
        "",
        "DONE WHEN",
        ...f.done.map((x) => `  [ ] ${x}`),
        "",
        ...mobileRead(),
        "",
        "DO",
        `  1. npm run agent-task -- start ${n}   · branch feature/${n}-${f.id.toLowerCase()} from origin/develop`,
        `  2. Build it: docs/mobile/FOUNDATION.md, section ${f.id}`,
        `  3. ${MOBILE_VERIFY}`,
        `  4. One PR into develop with "Hub tasks: #${n}", then npm run agent-task -- review ${n} "what changed · PR link · how verified"`,
      ].join("\n"),
    );
  }

  if (q) {
    const exact = MOBILE.screens.filter((s) => [s.key, s.route, s.name.toLowerCase(), ...s.features.map((x) => x.toLowerCase())].includes(q));
    const hits = exact.length ? exact : MOBILE.screens.filter((s) => `${s.route} ${s.name}`.toLowerCase().includes(q));
    if (hits.length !== 1) stop(hits.length ? `"${query}" matches ${hits.map((s) => s.route).join(", ")}. Use one of these routes.` : `No foundation part or screen matches "${query}". Run \`mobile\` for the list.`);
    const s = hits[0];
    const page = live ? (await findPages(s.route)).find((p) => p.route === s.route) : undefined;
    if (page) return printMobileBrief(page);
    return console.log([`SCREEN  ${s.name}  ${s.route}   (stage ${s.stage}, ${s.features.join(", ")})`, `        ${s.what}`, "", ...screenFacts(s.route), "", ...mobileRead(["docs/mobile/SCREENS.md   (this screen's section)"]), "", live ? "Not imported into the Hub yet: run the seed once, then start-page." : "No database configured, so cards and progress are not shown."].join("\n"));
  }

  const pages = live ? await findPages("mobile:/") : [];
  const checks = new Map(live ? (await PageCheck.find({ key: { $in: pages.map(pageKey) } }).lean()).map((c) => [c.key, c]) : []);
  let next = "";
  const line = (id: string, name: string, state: string, who: string | undefined, command: string, ready = true) => {
    if (!next && state === "to build" && ready) next = command;
    return `  ${(state === "done" ? "[x]" : "[ ]")} ${id.padEnd(24)} ${name.padEnd(30)} ${state}${who ? ` · ${who}` : ""}`;
  };
  const stateOf = (col?: string) => (col === "done" ? "done" : col === "review" || col === "qa" ? "in review" : col === "in_progress" ? "in progress" : "to build");
  const holder = (ids?: unknown[]) => names.get(String(ids?.[0] ?? ""));
  const out = [`MOBILE APP  ${MOBILE.foundation.length} foundation parts, ${MOBILE.screens.length} screens${live ? "" : "  (no database configured: progress not shown)"}`, "", `${MOBILE.stages[0].key}  ${MOBILE.stages[0].name}`];
  for (const x of MOBILE.foundation) {
    const c = cardOf(x.id);
    const state = stateOf(c?.column);
    out.push(line(x.id, x.title, state, state === "in progress" || state === "in review" ? holder(c?.assignees) : undefined, `npm run agent-task -- mobile ${x.id}`, x.needs.every((n) => cardOf(n)?.column === "done")));
  }
  // Screens wait for the whole foundation, so NEXT never points at a screen that has nothing to stand on.
  const standing = MOBILE.foundation.every((x) => cardOf(x.id)?.column === "done");
  for (const st of MOBILE.stages.slice(1)) {
    out.push("", `${st.key}  ${st.name}`);
    for (const s of MOBILE.screens.filter((x) => x.stage === st.key)) {
      const p = pages.find((x) => x.route === s.route);
      const check = p && checks.get(pageKey(p));
      const t = p && !check?.done ? await pageTasks(p) : {};
      const active = [t.be, t.fe].find((c) => c && c.column !== "done");
      const state = check?.done ? "done" : stateOf(active?.column);
      // A card that exists but has not moved yet still belongs to whoever took the screen.
      const who = active ? holder(active.assignees) : undefined;
      out.push(line(s.route, s.name, state, who, `npm run agent-task -- start-page "${s.route}"`, standing && !who));
    }
  }
  if (live && !pages.length) out.push("", "The screens are not imported into the Hub yet: an admin runs the seed once.");
  out.push("", next ? `NEXT →  ${next}` : "NEXT →  nothing is free: every part is done, held, or waits for one that is");
  console.log(out.join("\n"));
}

async function printBrief(p: Awaited<ReturnType<typeof pageBrief>>) {
  if (isMobileRoute(p.route)) return printMobileBrief(p);
  const tasks = await pageTasks(p);
  const ids = p.featureIds;
  const mods = modulesFor(ids);
  const slug = p.name.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "");
  const be = tasks.be ? `#${tasks.be.number}` : "(none yet: run start-page)";
  const fe = tasks.fe ? `#${tasks.fe.number}` : "(none yet: run start-page)";
  const meta = (p.meta ?? {}) as Record<string, string>;
  const out = [
    `PAGE  ${p.name}  ${p.route}`,
    `      ${p.notes}`,
    `      Section: ${p.group} · Phase ${meta.phase} · Roles ${meta.roles} · QA ${meta.qa || "—"}`,
    `      Hub tasks: BE ${be} · FE ${fe}`,
    "",
    "FEATURES (docs/product/FEATURES.md)",
    ...(featureRows(ids).length ? featureRows(ids) : ["  (none listed)"]),
    "",
    "READ BEFORE CODING (in this order)",
    "  AGENTS.md (root) · docs/team/BUILD_A_PAGE.md",
    "  docs/product/GLOSSARY.md (once) · docs/architecture/VALIDATION_AND_BUSINESS_RULES.md",
    ...(existsSync(join(REPO, VALIDATION_CATALOGUE)) ? [`  ${VALIDATION_CATALOGUE}   (field rules: every one goes in Zod AND Bean Validation AND a DB constraint)`] : []),
    "  docs/api/API_GUIDELINES.md · docs/database/DATA_MODEL.md · docs/architecture/MULTI_TENANCY.md",
    "  docs/design/DESIGN_LANGUAGE.md · docs/design/NAVIGATION.md",
    "  backend/marunthagam-api/AGENTS.md · apps/web/AGENTS.md · packages/ui/AGENTS.md · packages/api-client/AGENTS.md",
    ...mods.map((m) => `  backend/marunthagam-api/src/main/java/com/setupsworks/marunthagam/modules/${m}/AGENTS.md`),
    ...relatedDocs(p.route, ids).filter((d) => d !== VALIDATION_CATALOGUE).map((d) => `  ${d}   (mentions this page / its features)`),
    "",
    "WHAT EXISTS",
    ...existingCode(p.route),
    mods.length ? `  feature modules: ${mods.join(", ")}` : "  feature module: see docs/architecture/MODULES.md",
    "",
    "DONE WHEN (all of it, in this one PR; the PR description repeats this list with each line ticked)",
    ...doneWhen(ids, p.route),
    "",
    "DO",
    `  1. git switch develop && git pull && git switch -c feature/${tasks.be?.number ?? "<BE#>"}-${slug}`,
    "  2. SQL (if needed): new Flyway file V<yyyyMMddHHmm>__<what>.sql + DATA_MODEL.md",
    "  3. Backend: endpoints + Bean Validation + service rules + integration tests (incl. cross-tenant); regenerate OpenAPI + api-client",
    "  4. Frontend: screen in apps/web from packages/ui, TanStack Query hooks in features/<name>/queries.ts, Zod forms",
    `  5. ${VERIFY}`,
    `  6. One PR into develop, titled exactly:  ${prTitle(p, tasks.be?.number ?? "<BE#>", tasks.fe?.number ?? "<FE#>")}`,
    `     with the line "Hub tasks: #${tasks.be?.number ?? "<BE#>"} #${tasks.fe?.number ?? "<FE#>"}", DONE WHEN list ticked, screenshots light + dark, no AI attribution`,
    `  7. npm run agent-task -- finish-page "${p.route}" "what changed · PR link · how verified"   (add --partial if a later-phase feature is left)`,
    "  8. Stop. Nitheesh reviews and merges; the merge ticks BE / FE ready, the page, its features and both cards (Done).",
    "",
    "Unclear rule? Comment on the task, mention the owner (@prakalya for business / tax rules), and stop. Never invent rules.",
  ];
  console.log(out.join("\n"));
}

/** Hub links an agent prints so the developer can click straight to the cards and the Pages + prompts row. */
const hubBase = () => (process.env.HUB_PUBLIC_URL || "http://localhost:4100").replace(/\/+$/, "");
const cardLink = (t: { boardId: unknown; _id: unknown; number: number }) => `${hubBase()}/boards/${String(t.boardId)}?task=${String(t._id)}   (#${t.number})`;
const pagesLink = (route: string) => `${hubBase()}/ship/pages?q=${encodeURIComponent(route)}`;

async function startPage(query: string, me: UserLean) {
  const p = await pageBrief(query);
  const now = await phaseNow();
  const ph = String((p.meta as Record<string, unknown> | null)?.phase ?? "");
  if (!isMobileRoute(p.route) && PHASE_KEYS.indexOf(ph) > PHASE_KEYS.indexOf(now))
    console.warn(`Note: ${p.name} is a ${ph} page and the team is in ${now}. Pages go in phase order; see \`next\` for ${now} pages. Build only what ${now} needs and finish with --partial.`);
  const check = await PageCheck.findOne({ key: pageKey(p) }).lean();
  if (check?.done) stop(`${p.name} ${p.route} is already Completed.`);
  const { be, fe, created } = await ensurePageTasks(p as never, { actor: String(me._id), assignee: String(me._id), actorName: me.name }).catch((e) => {
    if (e instanceof PageTakenError) stop(e.message);
    throw e;
  });
  for (const t of [be, fe]) {
    mustOwn(t, me);
    if (t.column === "done") {
      // An earlier slice of this page was merged (--partial): reopen the card for the next slice.
      t.checklist.forEach((c) => (c.done = false));
      await t.save();
      await move(t, me, "in_progress");
      await addComment(t, me, `Reopened for the next slice of ${p.name} (AI agent).`);
      continue;
    }
    if (t.column === "in_progress") continue;
    if (!STARTABLE.includes(t.column)) {
      console.warn(`Note: ${tag(t)} is in "${await columnName(t, t.column)}"; left where it is.`);
      continue;
    }
    await move(t, me, "in_progress");
    await addComment(t, me, `Started page ${p.name} ${p.route} (AI agent). Frontend + backend on one branch.`);
  }
  if (created.length) console.log(`Created ${created.map((s) => (s === "be" ? `BE #${be.number}` : `FE #${fe.number}`)).join(" and ")} for ${me.name}.`);
  console.log(`BE #${be.number} and FE #${fe.number} are In progress (the Hub shows the page as In progress · ${me.name}, Complete after the merge).`);
  console.log(`  Page  ${pagesLink(p.route)}\n  BE    ${cardLink(be)}\n  FE    ${cardLink(fe)}\n`);
  await printBrief(p);
}

/** The page is built and its PR is open: tick both checklists, both cards → In review, Nitheesh notified. */
/**
 * The PR title for a page: what Nitheesh sees in the review queue. Names the Hub page, both cards, whether the
 * schema changed and the features, e.g. `feat(compliance): Prescription attachments page · BE #1278 FE #1279 · DB · CMP-03`.
 * `db` is true / false when known (finish-page reads the branch diff), undefined before any work (shows "DB if schema changes").
 */
function prTitle(p: { name: string; route: string; featureIds: string[] }, be: number | string, fe: number | string, opts: { db?: boolean; partial?: boolean } = {}) {
  const scope = isMobileRoute(p.route) ? "mobile" : p.route.split("/").filter(Boolean)[0]?.replace(/[^a-z0-9-]/gi, "").toLowerCase() || "web";
  const db = opts.db === undefined ? "DB if schema changes" : opts.db ? "DB" : "no DB";
  return `feat(${scope}): ${p.name} page · BE #${be} FE #${fe} · ${db} · ${p.featureIds.join(" ")}${opts.partial ? " · partial" : ""}`;
}

/** True when this branch adds a Flyway migration compared with origin/develop (false when git can't tell). */
function branchHasMigration(): boolean {
  try {
    return execSync("git diff --name-only origin/develop...HEAD", { cwd: join(process.cwd(), ".."), encoding: "utf8", stdio: ["ignore", "pipe", "ignore"] })
      .split("\n")
      .some((f) => /db\/migration\/V\d+__.*\.sql$/.test(f));
  } catch {
    return false;
  }
}

async function finishPage(query: string, summary: string, partial: boolean, me: UserLean) {
  const p = await pageBrief(query);
  const tasks = await pageTasks(p);
  if (!tasks.be || !tasks.fe) stop(`${p.name} has no BE / FE cards yet: start it with start-page first.`);
  const pr = /https:\/\/github\.com\/[\w.-]+\/[\w.-]+\/pull\/\d+/.exec(summary)?.[0];
  if (!pr) stop("Put the PR link (https://github.com/…/pull/<n>) in the summary: the page is finished only once its PR is open.");
  for (const t of [tasks.be!, tasks.fe!]) {
    mustOwn(t, me);
    if (t.column === "review") continue;
    if (t.column !== "in_progress") stop(`${tag(t)} is in "${await columnName(t, t.column)}", not In progress.`);
  }
  // A later-phase feature left on the page means only a slice is done: the merge must not complete the page.
  const idx = featureIndex();
  const now = await phaseNow();
  const slice = buildPhase(p.featureIds, idx, now);
  const later = p.featureIds.filter((f) => PHASE_KEYS.indexOf(idx.get(f)?.phase ?? "") > PHASE_KEYS.indexOf(slice));
  if (later.length && !partial) console.warn(`Note: ${later.join(", ")} belong to a later phase than ${slice}. If they are not built, re-run with --partial.`);
  await PageCheck.findOneAndUpdate({ key: pageKey(p) }, { partial }, { upsert: true });
  for (const t of [tasks.be!, tasks.fe!]) {
    if (t.column === "review") continue;
    t.checklist.forEach((c) => (c.done = true));
    t.set("autoContent", false);
    await t.save();
    await move(t, me, "review");
    await addComment(t, me, `@${REVIEWER} Page ${p.name} ${p.route} ready for review${partial ? " (partial: later-phase features left, the page stays open after merge)" : ""}.\n\n${summary.trim()}\n\nOn merge, CI ticks BE / FE ready${partial ? "" : ", completes the page and its finished features"} and moves both cards to Done.`);
  }
  console.log(`BE #${tasks.be!.number} and FE #${tasks.fe!.number} → In review. ${REVIEWER} was notified.\nPage  ${pagesLink(p.route)}\nBE    ${cardLink(tasks.be!)}\nFE    ${cardLink(tasks.fe!)}\nName the PR exactly:\n  ${prTitle(p, tasks.be!.number, tasks.fe!.number, { db: branchHasMigration(), partial })}\nThe PR description must contain this line (CI reads it on merge):\n  Hub tasks: #${tasks.be!.number} #${tasks.fe!.number}\nStop here: the merge ticks the page, its features and both cards.`);
}

/**
 * A PR was merged (CI, .github/workflows/hub-on-merge.yml, acting as Nitheesh). The PR's "Hub tasks:" line names the
 * cards: a page's BE / FE card completes the page; any other task moves to Done. Only cards In review are touched, so a
 * mistyped number can't close someone else's work.
 */
async function merged(n: string | undefined, prUrl: string, me: UserLean) {
  mustReview(me);
  const t = await load(n);
  if (t.column === "done") return console.log(`${tag(t)} is already Done.`);
  if (t.column !== "review") return console.warn(`Skipped ${tag(t)}: it is in "${await columnName(t, t.column)}", not In review.`);
  const check = await PageCheck.findOne({ $or: [{ beTask: t._id }, { feTask: t._id }] }).lean();
  if (!check) {
    await move(t, me, "done");
    await addComment(t, me, `Done: PR merged ${prUrl}`.trim());
    return console.log(`${tag(t)} → Done.`);
  }
  const [group, name] = check.key.split("|");
  const page = (await findPages(name)).find((x) => x.group === group);
  if (!page) stop(`Page ${check.key} is no longer in the catalogue.`);
  if (check.partial) {
    const tasks = await pageTasks(page!);
    for (const c of [tasks.be, tasks.fe]) {
      if (!c || c.column === "done") continue;
      await move(c, me, "done");
      await addComment(c, me, `Slice merged ${prUrl}. The page stays open for its later-phase features.`.trim());
    }
    await PageCheck.updateOne({ key: check.key }, { partial: false });
    return console.log(`${page!.name}: slice merged, cards Done, page left open (partial).`);
  }
  await completePage(page!.route, me);
  const tasks = await pageTasks(page!);
  for (const c of [tasks.be, tasks.fe]) if (c) await addComment(c, me, `Done: PR merged ${prUrl}. Page completed automatically.`.trim());
}

// Anyone may complete pages and features once the PR is merged; the card still has to be In review.
function mustReview(_me: UserLean) {}

function printMoved(moved: { number: number; featureId: string }[]) {
  console.log(moved.length ? `Features → Done: ${moved.map((m) => `#${m.number} ${m.featureId}`).join(", ")}` : "No feature has all its pages completed yet.");
}

/** After the page's PR is merged: tick BE + FE ready, move both cards to Done, complete the page, sync its features. */
async function completePage(query: string, me: UserLean) {
  mustReview(me);
  const found = await findPages(query);
  // An exact route wins (several pages can share a prefix: /masters and /masters/products).
  const p = found.find((x) => x.route === query) ?? (await pageBrief(query));
  const tasks = await pageTasks(p);
  const now = new Date();
  await PageCheck.findOneAndUpdate({ key: pageKey(p) }, { be: { done: true, by: me._id, at: now }, fe: { done: true, by: me._id, at: now } }, { upsert: true });
  for (const t of [tasks.be, tasks.fe]) if (t && t.column !== "done") await move(t, me, "done");
  const completed = await completeIfBuilt(pageKey(p), String(me._id));
  console.log(`${p.name} ${p.route}: BE + FE ready${tasks.be ? `, BE #${tasks.be.number}` : ""}${tasks.fe ? `, FE #${tasks.fe.number}` : ""} Done, page ${completed ? "Completed" : "was already Completed"}.`);
  printMoved(await syncFeatures(String(me._id), p.featureIds));
}

/** What is still open on Hub → Not built yet. */
async function printGaps() {
  const states = new Map((await gapStates()).map((s) => [s.gapId, s]));
  const left = GAPS.filter((g) => states.get(g.id)?.state !== "done");
  console.log(`${left.length} of ${GAPS.length} gaps left:`);
  for (const g of left) {
    const s = states.get(g.id);
    console.log(`  ${g.id.padEnd(22)} ${g.area}: ${g.title}${s ? ` (in progress: ${s.by})` : ""}`);
  }
}

/** A merged PR's "Gaps:" line (CI), or by hand. An unknown id is reported and skipped, the others are still marked. */
async function gapsDone(ids: string[], pr: string, me: UserLean) {
  for (const id of ids) {
    if (!GAPS.some((g) => g.id === id)) {
      console.warn(`Skipped "${id}": no such gap.`);
      continue;
    }
    await changeGap(id, "done", { id: String(me._id), name: me.name, admin: true }, pr);
    console.log(`Gap ${id} → Done.`);
  }
}

async function main() {
  const [cmd, num, ...rest] = process.argv.slice(2);
  if (!cmd || cmd === "help") {
    console.log('Usage: npm run agent-task -- <show|start|check|comment|review> <task#> [...]\n       npm run agent-task -- <page|start-page|complete-page> "<page name or route>"  (see docs/team/BUILD_A_PAGE.md)\n       npm run agent-task -- finish-page "<page>" "<summary + PR link>" [--partial]\n       npm run agent-task -- merged <task#> --pr <url>   (CI, on merge)\n       npm run agent-task -- next [Pn] · phase [Pn] · feature <ID>   (board-wise views, read-only)\n       npm run agent-task -- mobile [MF-01 | screen]   (mobile app plan and briefs, read-only)\n       npm run agent-task -- sync-features\n       npm run agent-task -- gaps · gap-done <id…> [--pr <url>]   (Hub → Not built yet)');
    return;
  }
  if (cmd === "done") stop("Agents never move tasks to Done. Use `review`; Nitheesh moves it to Done after checking.");
  // The plan itself is in the repo, so a brief is readable before the database is set up.
  if (cmd === "mobile") {
    const db = process.env.MONGODB_URI;
    if (db) await mongoose.connect(db);
    return printMobile([num, ...rest].filter(Boolean).join(" "), !!db);
  }
  const uri = process.env.MONGODB_URI ?? stop("Set MONGODB_URI in .env.local (the hub database).");
  await mongoose.connect(uri);
  if (cmd === "sync-features") {
    const me = await actor();
    mustReview(me);
    return printMoved(await syncFeatures(String(me._id)));
  }
  // Board-wise views (read-only). `next` needs to know who you are; `phase` and `feature` don't.
  if (cmd === "next") return printNext(await actor(), num);
  if (cmd === "phase") return printPhase(num);
  if (cmd === "feature") {
    if (!/^[A-Za-z]{2,4}-\d+$/.test(num ?? "")) stop('Give a feature ID, e.g. "CAT-02".');
    return printFeature(num);
  }
  if (cmd === "gaps") return printGaps();
  if (cmd === "gap-done") {
    const i = rest.indexOf("--pr");
    const pr = i >= 0 ? (rest[i + 1] ?? "") : "";
    const ids = [num, ...rest.slice(0, i >= 0 ? i : rest.length)].filter((x): x is string => !!x && x !== "--pr");
    if (!ids.length) stop("Usage: gap-done <id…> [--pr <url>]");
    return gapsDone(ids, pr, await actor());
  }
  if (cmd === "merged") {
    const i = rest.indexOf("--pr");
    const pr = i >= 0 ? (rest[i + 1] ?? "") : "";
    const nums = [num, ...rest.slice(0, i >= 0 ? i : rest.length)].filter(Boolean);
    const me = await actor();
    // BE and FE of one page arrive together: the first completes the page and Done-s both, the second is then skipped.
    for (const n of nums) await merged(n, pr, me);
    return;
  }
  if (cmd === "finish-page") {
    const partial = rest.includes("--partial");
    const summary = rest.filter((r) => r !== "--partial").join(" ");
    if (!num || !summary.trim()) stop('Usage: finish-page "<page name or route>" "<what changed · PR link · how verified>" [--partial]');
    return finishPage(num, summary, partial, await actor());
  }
  if (cmd === "page" || cmd === "start-page" || cmd === "complete-page") {
    const query = [num, ...rest].filter(Boolean).join(" ");
    if (!query) stop('Give the page name or route, e.g. "Team" or /onboarding/team.');
    if (cmd === "page") return printBrief(await pageBrief(query));
    if (cmd === "complete-page") return completePage(query, await actor());
    return startPage(query, await actor());
  }
  const t = await load(num);
  // Reading needs no identity; every write is done as HUB_AGENT_AS.
  if (cmd === "show") return show(t);
  const me = await actor();

  switch (cmd) {
    case "start": {
      // Anyone may take any task that has not started yet (the team shares pages); it is assigned to them from here on.
      if (!t.assignees.map(String).includes(String(me._id))) {
        if (!STARTABLE.includes(t.column)) mustOwn(t, me);
        const names = (await User.find({ _id: { $in: t.assignees } }).select("name").lean()).map((u) => u.name);
        t.assignees = [me._id] as never;
        await t.save();
        await logActivity({ boardId: String(t.boardId), taskId: String(t._id), actor: String(me._id), action: "took the task", detail: tag(t) });
        await addComment(t, me, names.length ? `Taken over from ${names.join(", ")}.` : "Taken (it had no assignee).");
      }
      if (!STARTABLE.includes(t.column)) stop(`${tag(t)} is in "${await columnName(t, t.column)}"; only Backlog / To do tasks can be started.`);
      const open = await Task.find({ assignees: me._id, column: "in_progress", archived: false, _id: { $ne: t._id } }).select("number title").lean();
      if (open.length) console.warn(`Note: ${me.name} already has in progress: ${open.map((o) => `#${o.number}`).join(", ")}. Finish one step before the next.`);
      const was = t.column;
      await move(t, me, "in_progress");
      if (was !== "in_progress") await addComment(t, me, "Started (AI agent).");
      await show(t);
      break;
    }

    case "check": {
      mustOwn(t, me);
      if (!t.checklist.length) stop(`${tag(t)} has no checklist.`);
      const picks = rest.includes("all") ? t.checklist.map((_, i) => i + 1) : rest.map(Number);
      if (!picks.length || picks.some((i) => !Number.isInteger(i) || i < 1 || i > t.checklist.length))
        stop(`Give checklist numbers between 1 and ${t.checklist.length}, or "all".`);
      for (const i of picks) t.checklist[i - 1].done = true;
      t.set("autoContent", false); // the checklist now has real progress; the seed must not regenerate it
      await t.save();
      await logActivity({ boardId: String(t.boardId), taskId: String(t._id), actor: String(me._id), action: "updated the checklist", detail: tag(t) });
      console.log(`Ticked ${picks.join(", ")} on ${tag(t)} (${t.checklist.filter((c) => c.done).length}/${t.checklist.length} done).`);
      break;
    }

    case "comment":
      // Comments change no state, and the accept / review flows must be able to leave findings on a card someone else owns.
      await addComment(t, me, rest.join(" "));
      console.log(`Commented on ${tag(t)}.`);
      break;

    case "review": {
      mustOwn(t, me);
      if (t.column !== "in_progress") stop(`${tag(t)} is in "${await columnName(t, t.column)}"; start it first (only In progress tasks go to review).`);
      const allowOpen = rest.includes("--allow-open");
      const summary = rest.filter((r) => r !== "--allow-open").join(" ").trim();
      if (!summary) stop('Give a summary: what changed, the PR link and how it was verified, in quotes.');
      const open = t.checklist.map((c, i) => (c.done ? null : `${i + 1}. ${c.text}`)).filter(Boolean);
      if (open.length && !allowOpen)
        stop(`Checklist items still open:\n  ${open.join("\n  ")}\nTick them with \`check\`, or pass --allow-open and explain why in the summary.`);
      const mention = new RegExp(`@${REVIEWER}\\b`, "i").test(summary) ? "" : `@${REVIEWER} `;
      await move(t, me, "review");
      await addComment(t, me, `${mention}Ready for review.\n\n${summary}${open.length ? `\n\nStill open:\n- ${open.join("\n- ")}` : ""}`);
      console.log(`${tag(t)} → In review. ${REVIEWER} was notified.`);
      break;
    }

    default:
      stop(`Unknown command "${cmd}". Use show, start, check, comment, review, page, start-page, finish-page, merged, complete-page, next, phase, feature, mobile or sync-features.`);
  }
}

main()
  .catch((e) => {
    console.error(e instanceof Stop ? e.message : e);
    process.exitCode = 1;
  })
  .finally(() => mongoose.disconnect());
