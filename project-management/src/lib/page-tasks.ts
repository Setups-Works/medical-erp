import { Types } from "mongoose";
import { logActivity, notify } from "./actions";
import { isMobileRoute } from "./mobile";
import { Board, PageCheck, ProductItem, Task, User, nextTaskNumber } from "./models";

/**
 * A page from docs/product/PAGES.md is built by one developer, frontend and backend together (root AGENTS.md §8).
 * It gets two Hub cards, Backend and Frontend, created when someone starts the page, both assigned to them.
 * Any developer may take any open page (first come, first served, in phase order); PAGES.md owners are a hint.
 * Shared by the Pages list (/api/pages/task) and `npm run agent-task -- start-page`.
 */

export type Side = "be" | "fe";
export const SIDES: Side[] = ["be", "fe"];
const LABEL: Record<Side, string> = { be: "Backend", fe: "Frontend" };

const CHECKLIST: Record<Side, string[]> = {
  be: [
    "Every feature on the page covered (FEATURES.md rows in the brief)",
    "Flyway migration if the data model changes, plus DATA_MODEL.md (or comment: no schema change)",
    "Endpoints with Bean Validation (every field rule in the validation catalogue) and Problem Details",
    "Integration tests incl. cross-tenant",
    "OpenAPI spec + api-client regenerated",
    "./mvnw verify green",
    "PR opened to develop",
  ],
  fe: [
    "Screen built from packages/ui per DESIGN_LANGUAGE.md",
    "Wired to marunthagam-api via api-client and TanStack Query",
    "Zod form validation matching the backend rules (packages/validation)",
    "Keyboard, 1280 px and 375 px checked, Light / Dark",
    "pnpm typecheck && pnpm test && pnpm check:design && pnpm check:hardcode && pnpm check:api green",
    "PR opened to develop",
  ],
};

/** A phone app screen has the same two cards; most of its endpoints already exist. */
const MOBILE_CHECKLIST: Record<Side, string[]> = {
  be: [
    "Endpoints in docs/mobile/SCREENS.md checked against what the screen needs (or comment: nothing to add)",
    "Anything new: in the owning module, Bean Validation, audit, cross-tenant test, OpenAPI + api-client regenerated",
    "PR opened to develop",
  ],
  fe: [
    "Everything under Shows and Does works on the real API",
    "Matches the mock-up, light and dark, small and large phone, large text",
    "Loading, empty, error, no permission and no connection states",
    "Unit test per rule, component test, Maestro flow",
    "pnpm --filter mobile typecheck && pnpm --filter mobile test green",
    "PR opened to develop",
  ],
};

/** The page is already being built by someone else (first come, first served: docs/team/BUILD_A_PAGE.md). */
export class PageTakenError extends Error {
  constructor(public readonly by: string) {
    super(`This page is already being built by ${by}. Pick another one (npm run agent-task -- next).`);
  }
}

type PageDoc = { _id: unknown; group: string; name: string; route: string; notes: string; featureIds: string[]; meta?: Record<string, unknown> | null };

export const pageKey = (p: { group: string; name: string }) => `${p.group}|${p.name}`;
const sourceKey = (side: Side, key: string) => `page:${side}:${key}`;

function description(p: PageDoc, side: Side) {
  const mobile = isMobileRoute(p.route);
  return [
    `**Page:** ${p.name} \`${p.route}\``,
    `**What it does:** ${p.notes}`,
    `**Features:** ${p.featureIds.join(", ") || "none"}`,
    "",
    mobile
      ? side === "be"
        ? "The phone uses the endpoints the web already has (docs/mobile/SCREENS.md). Add only what is missing, in the module that owns it, with a cross-tenant test."
        : "Build the screen in `apps/mobile` from `src/ui`, on the real endpoints through `packages/api-client`. Mock-up and prompt: Hub → Mobile app."
      : side === "be"
      ? "Build every endpoint this page calls in `backend/marunthagam-api`: Flyway migration if the data model changes, service + controller, integration test with a cross-tenant case, OpenAPI regenerated. If the page needs no backend work, comment that and tick the items."
      : "Build the screen in `apps/web` wired to the real endpoints through `packages/api-client` (MSW mocks only for local dev), Zod validation, keyboard + 1280 / 375 px checks.",
    "",
    `Playbook: ${mobile ? "docs/mobile/BUILD_A_SCREEN.md" : "docs/team/BUILD_A_PAGE.md"}. One developer builds frontend + backend (+ SQL) on one branch from develop, one PR. Nitheesh reviews and merges.`,
  ].join("\n");
}

/** Finds a page by exact route, exact name, or a unique partial name / route match (case-insensitive). */
export async function findPages(query: string) {
  // "<section>|<page>" picks one page when two sections list the same name and route.
  const [groupPart, ...rest] = query.includes("|") ? query.split("|") : [null, query];
  const group = groupPart?.trim().toLowerCase();
  const q = rest.join("|").trim().toLowerCase().replace(/\s+page$/, "");
  const all = (await ProductItem.find({ kind: "page" }).sort({ order: 1 }).lean()) as unknown as PageDoc[];
  const pages = group ? all.filter((p) => p.group.toLowerCase().startsWith(group)) : all;
  const exact = pages.filter((p) => p.route.toLowerCase() === q || p.name.toLowerCase() === q || p.route.toLowerCase() === `/${q}`);
  if (exact.length) return exact;
  return pages.filter((p) => p.name.toLowerCase().includes(q) || p.route.toLowerCase().includes(q));
}

export async function pageTasks(p: PageDoc) {
  const key = pageKey(p);
  const check = await PageCheck.findOne({ key }).lean();
  const out: Partial<Record<Side, NonNullable<Awaited<ReturnType<typeof findTask>>>>> = {};
  for (const side of SIDES) {
    const linked = check?.[`${side}Task`];
    const t = (linked ? await findTask({ _id: linked }) : null) ?? (await findTask({ sourceKey: sourceKey(side, key) }));
    if (t) out[side] = t;
  }
  return out;
}
const findTask = (filter: Record<string, unknown>) => Task.findOne({ ...filter, archived: false }).exec();

/**
 * Returns the page's Backend and Frontend cards, creating the missing ones (assigned to `assignee`) and
 * linking them to the page. Never duplicates a card. Unassigned existing cards are given to `assignee`.
 */
export async function ensurePageTasks(p: PageDoc, opts: { actor: string; assignee: string; actorName: string }) {
  const key = pageKey(p);
  const found = await pageTasks(p);
  // Any developer may take any open page, but only one at a time: a card held by someone else means it's taken.
  // A card that is Done belongs to a merged earlier slice (partial page) and may be taken again.
  for (const side of SIDES) {
    const t = found[side];
    if (t && t.column !== "done" && t.assignees.length && !t.assignees.map(String).includes(opts.assignee)) {
      const holder = await User.findById(t.assignees[0]).select("name").lean();
      throw new PageTakenError(holder?.name ?? "someone else");
    }
  }
  const phase = String(p.meta?.phase ?? "");
  const board = (await Board.findOne({ kind: "phase", phase, archived: false }).lean()) ?? (await Board.findOne({ kind: "backlog" }).lean());
  if (!board) throw new Error("No board to put the page tasks on.");
  const column = board.columns.some((c) => c.key === "todo") ? "todo" : board.columns[0].key;
  const created: Side[] = [];

  for (const side of SIDES) {
    let t = found[side];
    if (!t) {
      const last = await Task.findOne({ boardId: board._id, column }).sort({ order: -1 }).lean();
      t = await Task.create({
        boardId: board._id,
        column,
        order: (last?.order ?? 0) + 1000,
        number: await nextTaskNumber(),
        title: `${LABEL[side]} · ${p.name} ${p.route}`,
        description: description(p, side),
        phase,
        area: side === "be" ? "backend" : "frontend",
        labels: ["page", side === "be" ? "backend" : "frontend"],
        assignees: [new Types.ObjectId(opts.assignee)],
        checklist: (isMobileRoute(p.route) ? MOBILE_CHECKLIST : CHECKLIST)[side].map((text) => ({ text, done: false })),
        sourceKey: sourceKey(side, key),
        createdBy: opts.actor,
      });
      created.push(side);
      const id = String(t._id);
      await logActivity({ boardId: String(board._id), taskId: id, actor: opts.actor, action: "created task", detail: `#${t.number} ${t.title}` });
      if (opts.assignee !== opts.actor)
        await notify({ users: [opts.assignee], actor: opts.actor, type: "assigned", text: `${opts.actorName} assigned you #${t.number} ${t.title}`, boardId: String(board._id), taskId: id });
    } else if (!t.assignees.map(String).includes(opts.assignee)) {
      // Unassigned, or Done from an earlier slice: the person starting the page now holds it.
      t.assignees = [new Types.ObjectId(opts.assignee)] as never;
      await t.save();
    }
    found[side] = t;
  }
  await PageCheck.findOneAndUpdate({ key }, { beTask: found.be!._id, feTask: found.fe!._id }, { upsert: true });
  return { be: found.be!, fe: found.fe!, created };
}
