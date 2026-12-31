import { logActivity } from "./actions";
import { GapState } from "./models";
import { GAPS } from "./not-built";

export type GapRow = { gapId: string; state: "started" | "done"; by: string; pr: string; at: string };
export type GapActor = { id: string; name: string; admin: boolean };

export class GapError extends Error {
  constructor(
    public status: number,
    message: string,
  ) {
    super(message);
  }
}

export async function gapStates(): Promise<GapRow[]> {
  const rows = await GapState.find().lean();
  return rows.map((r) => ({ gapId: r.gapId, state: r.state, by: r.by ?? "", pr: r.pr ?? "", at: r.updatedAt.toISOString() }));
}

/** claim: take a free gap. release: give it back. done / reopen: the merge (or an admin) says it is built, or is not. */
export async function changeGap(gapId: string, action: "claim" | "release" | "done" | "reopen", who: GapActor, pr = "") {
  const gap = GAPS.find((g) => g.id === gapId);
  if (!gap) throw new GapError(404, `There is no gap “${gapId}” on Not built yet.`);
  const now = await GapState.findOne({ gapId }).lean();
  const othersClaim = now?.state === "started" && now.by !== who.name;
  if (action === "claim") {
    if (now?.state === "done") return;
    if (othersClaim && !who.admin) throw new GapError(409, `“${gap.title}” is being built by ${now.by}.`);
    await GapState.updateOne({ gapId }, { state: "started", by: who.name, pr: "" }, { upsert: true });
  } else if (action === "done") {
    await GapState.updateOne({ gapId }, { state: "done", by: now?.by || who.name, pr }, { upsert: true });
  } else {
    if (action === "release" && othersClaim && !who.admin) throw new GapError(409, `Only ${now.by} or an admin can release it.`);
    if (action === "release" && now?.state === "done") return;
    await GapState.deleteOne({ gapId });
  }
  const verb = { claim: "started a gap", release: "released a gap", done: "built a gap", reopen: "reopened a gap" }[action];
  await logActivity({ actor: who.id, action: verb, detail: gap.title });
}
