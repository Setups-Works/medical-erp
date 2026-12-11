import { z } from "zod";
import { logActivity } from "@/lib/actions";
import { body, requireAdmin, route } from "@/lib/api";
import { publish } from "@/lib/events";
import { completeIfBuilt, syncFeatures } from "@/lib/feature-sync";
import { Board, PageCheck, ProductItem, Task } from "@/lib/models";

const schema = z.object({ group: z.string().min(1).max(200), name: z.string().min(1).max(200) });

/**
 * Nitheesh accepts a page after reviewing its PR (same effect as `agent-task complete-page`): BE + FE ready ticked,
 * both page cards → Done, the page Completed, and every feature whose pages are all Completed → Done.
 * Admin only: ticking is the reviewer's call, never the builder's or an AI agent's.
 */
export const POST = route(async (req, { session }) => {
  requireAdmin(session);
  const { group, name } = await body(req, schema);
  const key = `${group}|${name}`;
  const now = new Date();
  const check = await PageCheck.findOneAndUpdate({ key }, { be: { done: true, by: session.uid, at: now }, fe: { done: true, by: session.uid, at: now } }, { upsert: true, new: true });
  const cardIds = [check?.beTask, check?.feTask].filter(Boolean);
  const cards = await Task.find({ _id: { $in: cardIds }, archived: false, column: { $ne: "done" } });
  for (const t of cards) {
    const board = await Board.findById(t.boardId).lean();
    if (!board?.columns.some((c) => c.key === "done")) continue;
    const from = board.columns.find((c) => c.key === t.column)?.name ?? t.column;
    t.column = "done";
    t.order = Date.now();
    await t.save();
    await logActivity({ boardId: String(t.boardId), taskId: String(t._id), actor: session.uid, action: "moved", detail: `#${t.number}: ${from} → Done (page accepted)` });
  }
  await logActivity({ actor: session.uid, action: "accepted page", detail: `${name} (${group.split(".")[0]})` });
  const completed = await completeIfBuilt(key, session.uid);
  const page = (await ProductItem.findOne({ kind: "page", group, name }).select("featureIds").lean()) as { featureIds?: string[] } | null;
  const features = (await syncFeatures(session.uid, page?.featureIds ?? [])).map((m) => m.number);
  publish({ type: "product.changed", actor: session.uid });
  return { ok: true, completed, features };
});
