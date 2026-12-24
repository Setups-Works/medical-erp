import { z } from "zod";
import { HttpError, body, requireAdmin, route } from "@/lib/api";
import { publish } from "@/lib/events";
import { GapError, changeGap, gapStates } from "@/lib/gap-state";

export const GET = route(async () => gapStates());

const schema = z.object({ id: z.string().min(1).max(60), action: z.enum(["claim", "release", "done", "reopen"]) });

/** Claim or release a gap; marking it built or open again by hand is for admins (the merge does it otherwise). */
export const POST = route(async (req, { session }) => {
  const { id, action } = await body(req, schema);
  if (action === "done" || action === "reopen") requireAdmin(session);
  await changeGap(id, action, { id: session.uid, name: session.name, admin: session.role === "admin" }).catch((e) => {
    if (e instanceof GapError) throw new HttpError(e.status, e.message);
    throw e;
  });
  publish({ type: "product.changed", actor: session.uid });
  return { ok: true };
});
