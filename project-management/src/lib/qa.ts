import raw from "@/generated/qa.json";
import { logActivity, notify } from "./actions";
import { HttpError } from "./api";
import { Board, Comment, DEFAULT_COLUMNS, PageCheck, QaTargetState, Task, User, nextTaskNumber } from "./models";
import { buildTargets, type QaCase, type QaFacts, type QaKind, type QaTarget } from "./qa-cases";

/** Hub → QA testing, server side: the catalogue of targets, who tests each, the results, and the bug cards they open. */

export type QaStatus = "ok" | "bug" | "blocked" | "skipped";
/** One catalogue row, without the steps (those come with the target). */
export type QaRow = Pick<QaTarget, "key" | "kind" | "group" | "name" | "sub" | "planned" | "phase"> & { cases: string[] };
export type QaBugTask = { id: string; number: number; boardId: string; column: string };
export type QaResult = { caseId: string; status: QaStatus; note: string; tester: string; at: string; task: QaBugTask | null };
export type QaState = { key: string; tester: string | null; results: QaResult[] };
export type QaDetail = Omit<QaTarget, "cases"> & { cases: QaCase[] };

const targets = buildTargets(raw as unknown as QaFacts);
const byKey = new Map(targets.map((t) => [t.key, t]));
/** Every GET without an id in its address: where real ids for a request come from. */
export const LISTS = targets.flatMap((t) => (t.request?.method === "GET" && !t.request.path.includes("{") ? [t.request.path] : []));
export const GETS = new Set(targets.flatMap((t) => (t.request?.method === "GET" ? [t.request.path] : [])));
const BOARD_KEY = "qa-bugs";
const link = (key: string) => `/qa?t=${encodeURIComponent(key)}`;
const KIND: Record<QaKind, string> = { flow: "flow", page: "page", endpoint: "endpoint" };

export const qaCatalogue = (): QaRow[] => targets.map(({ key, kind, group, name, sub, planned, phase, cases }) => ({ key, kind, group, name, sub, planned, phase, cases: cases.map((c) => c.id) }));

export function qaTarget(key: string): QaDetail {
  const t = byKey.get(key);
  if (!t) throw new HttpError(404, "That test doesn’t exist any more.");
  return { ...t, curl: t.curl?.replaceAll("{today}", new Date().toISOString().slice(0, 10)) };
}

export async function qaStates(): Promise<QaState[]> {
  const rows = await QaTargetState.find().lean();
  const ids = rows.flatMap((r) => r.results.map((x) => x.bugTask).filter(Boolean));
  const tasks = new Map((ids.length ? await Task.find({ _id: { $in: ids }, archived: false }).select("number boardId column").lean() : []).map((t) => [String(t._id), t]));
  return rows
    .filter((r) => byKey.has(r.key))
    .map((r) => {
      const live = new Set(byKey.get(r.key)!.cases.map((c) => c.id));
      return {
        key: r.key,
        tester: r.tester ? String(r.tester) : null,
        results: r.results
          .filter((x) => live.has(x.caseId))
          .map((x) => {
            const t = x.bugTask ? tasks.get(String(x.bugTask)) : undefined;
            return { caseId: x.caseId, status: x.status, note: x.note ?? "", tester: String(x.tester), at: x.at.toISOString(), task: t ? { id: String(t._id), number: t.number, boardId: String(t.boardId), column: t.column } : null };
          }),
      };
    });
}

type Actor = { uid: string; name: string };

async function person(id: string) {
  const u = await User.findOne({ _id: id, active: true }).select("name").lean();
  if (!u) throw new HttpError(400, "Choose someone who is still on the team.");
  return { id, name: u.name };
}

/** Chooses who tests these targets (null = nobody yet). One notification, however many were given. */
export async function assignTester(keys: string[], tester: string | null, who: Actor) {
  const known = [...new Set(keys)].filter((k) => byKey.has(k));
  if (!known.length) throw new HttpError(404, "Those tests don’t exist any more.");
  const to = tester ? await person(tester) : null;
  await QaTargetState.bulkWrite(known.map((key) => ({ updateOne: { filter: { key }, update: { $set: { tester: (tester ?? null) as never } }, upsert: true } })));
  const what = known.length === 1 ? `the ${KIND[byKey.get(known[0])!.kind]} ${byKey.get(known[0])!.name}` : `${known.length} tests`;
  await logActivity({ actor: who.uid, action: "chose the tester", detail: `${what} → ${to?.name ?? "nobody"}` });
  if (to) await notify({ users: [to.id], actor: who.uid, type: "assigned", text: `${who.name} asked you to test ${what}`, href: known.length === 1 ? link(known[0]) : "/qa?who=me" });
}

export type ResultInput = { key: string; caseId: string; status: QaStatus; note: string; tester?: string; severity: "critical" | "major" | "minor"; assignee?: string };

export async function recordResult(input: ResultInput, who: Actor) {
  const target = qaTarget(input.key);
  const check = target.cases.find((c) => c.id === input.caseId);
  if (!check) throw new HttpError(404, "That check doesn’t exist any more.");
  const before = await QaTargetState.findOne({ key: input.key }).lean();
  const tester = await person(input.tester ?? (before?.tester ? String(before.tester) : who.uid));
  const previous = before?.results.find((r) => r.caseId === input.caseId);
  const oldTask = previous?.bugTask ? await Task.findOne({ _id: previous.bugTask, archived: false }) : null;

  let bugTask = oldTask ? String(oldTask._id) : null;
  if (input.status === "bug") {
    if (oldTask) await reopen(oldTask, input.note, who);
    else bugTask = await openBug(target, check, input, tester, who);
  } else if (input.status === "ok" && oldTask && oldTask.column !== "done") {
    oldTask.column = "done";
    await oldTask.save();
    await say(oldTask, `Tested again by ${tester.name}: OK.`, who);
    await logActivity({ boardId: String(oldTask.boardId), taskId: bugTask!, actor: who.uid, action: "moved", detail: `#${oldTask.number} → Done (tested again, OK)` });
  }

  const result = { caseId: input.caseId, status: input.status, note: input.note, tester: tester.id, recordedBy: who.uid, at: new Date(), bugTask } as never;
  // Per-case steps, so two people testing different checks of one page do not overwrite each other.
  await QaTargetState.bulkWrite([
    { updateOne: { filter: { key: input.key }, update: { $setOnInsert: { results: [] } }, upsert: true } },
    { updateOne: { filter: { key: input.key, tester: null }, update: { $set: { tester: tester.id as never } } } },
    { updateOne: { filter: { key: input.key }, update: { $pull: { results: { caseId: input.caseId } } } } },
    { updateOne: { filter: { key: input.key }, update: { $push: { results: result } } } },
  ]);
  const word = { ok: "tested OK", bug: "found a bug in", blocked: "could not test", skipped: "skipped" }[input.status];
  await logActivity({ actor: who.uid, action: word, detail: `${target.name}: ${check.title}${tester.id === who.uid ? "" : ` (tested by ${tester.name})`}` });
  await syncPageTick(target, who);
  const card = bugTask ? await Task.findById(bugTask).select("boardId").lean() : null;
  return { task: card ? { id: bugTask!, boardId: String(card.boardId) } : null };
}

/** Takes a result back, as if the check was never run. Its bug card stays on the board. */
export async function clearResult(key: string, caseId: string, who: Actor) {
  const target = qaTarget(key);
  await QaTargetState.updateOne({ key }, { $pull: { results: { caseId } } });
  await logActivity({ actor: who.uid, action: "cleared a test result", detail: `${target.name}: ${target.cases.find((c) => c.id === caseId)?.title ?? caseId}` });
  await syncPageTick(target, who);
}

/** Pages list → "QA passed" follows the results: on when every check is OK or skipped, off again on a bug. */
async function syncPageTick(target: QaDetail, who: Actor) {
  if (target.kind !== "page") return;
  const key = target.key.slice("page:".length);
  const results = new Map(((await QaTargetState.findOne({ key: target.key }).lean())?.results ?? []).map((r) => [r.caseId, r.status]));
  const passed = target.cases.every((c) => ["ok", "skipped"].includes(results.get(c.id) ?? "")) && [...results.values()].includes("ok");
  const now = !!(await PageCheck.findOne({ key }).select("qa").lean())?.qa?.done;
  if (now === passed) return;
  await PageCheck.updateOne({ key }, { $set: { qa: { done: passed, by: who.uid, at: new Date() } } }, { upsert: true });
  await logActivity({ actor: who.uid, action: passed ? "marked page QA passed" : "unmarked page QA passed", detail: `${target.name} (from QA testing)` });
}

type TaskDoc = InstanceType<typeof Task>;

async function say(task: TaskDoc, text: string, who: Actor) {
  await Comment.create({ targetType: "task", targetId: task._id, boardId: task.boardId, author: who.uid, body: text, mentions: [] });
  await Task.updateOne({ _id: task._id }, { $inc: { commentCount: 1 } });
}

async function reopen(task: TaskDoc, note: string, who: Actor) {
  const closed = task.column === "done";
  if (closed) {
    task.column = "todo";
    await task.save();
  }
  await say(task, `${closed ? "Tested again: the bug is still there." : "Seen again."} ${note}`, who);
  const ref = { boardId: String(task.boardId), taskId: String(task._id) };
  if (closed) await logActivity({ ...ref, actor: who.uid, action: "reopened", detail: `#${task.number} ${task.title}` });
  await notify({ ...ref, users: task.assignees.map(String), actor: who.uid, type: "commented", text: `${who.name} tested #${task.number} again: still a bug` });
}

async function openBug(target: QaDetail, check: QaCase, input: ResultInput, tester: { name: string }, who: Actor) {
  const board = await Board.findOneAndUpdate(
    { key: BOARD_KEY },
    { $setOnInsert: { key: BOARD_KEY, name: "QA bugs", description: "Bugs found in Hub → QA testing. Move a card to Done when the fix is merged; the tester then checks it again.", kind: "custom", columns: DEFAULT_COLUMNS, order: 60, createdBy: who.uid } },
    { upsert: true, new: true },
  ).lean();
  if (input.assignee) await person(input.assignee);
  const boardId = String(board!._id);
  const bullets = (a: string[]) => a.map((x) => `- ${x.trim()}`).join("\n");
  const task = await Task.create({
    boardId,
    column: "todo",
    order: Date.now(),
    number: await nextTaskNumber(),
    title: `Bug: ${target.name}: ${input.note.split("\n")[0]}`.slice(0, 300),
    description: [
      `### What happened\n${input.note}`,
      `### Where\n- ${target.kind === "endpoint" ? "Endpoint" : target.kind === "page" ? "Page" : "Flow"}: \`${target.sub}\`\n- Check: ${check.title}\n- Found by: ${tester.name}`,
      `### Steps\n${bullets(check.steps)}`,
      `### What should happen\n${bullets(check.expected)}`,
      `### Done when\n- The fix is merged and this check passes again in Hub → QA testing.`,
    ].join("\n\n"),
    phase: target.phase,
    area: "qa",
    labels: ["bug", input.severity],
    assignees: input.assignee ? [input.assignee] : [],
    priority: { critical: "high", major: "medium", minor: "low" }[input.severity],
    createdBy: who.uid,
  });
  const ref = { boardId, taskId: String(task._id) };
  await logActivity({ ...ref, actor: who.uid, action: "created task", detail: `#${task.number} ${task.title}` });
  if (input.assignee) await notify({ ...ref, users: [input.assignee], actor: who.uid, type: "assigned", text: `${who.name} found a bug for you: #${task.number} ${target.name}` });
  return ref.taskId;
}
