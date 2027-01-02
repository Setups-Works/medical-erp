import { z } from "zod";
import { body, route } from "@/lib/api";
import { publish } from "@/lib/events";
import { assignTester, clearResult, qaStates, recordResult } from "@/lib/qa";

/** Testers and results so far; targets nobody touched are left out. */
export const GET = route(async () => qaStates());

const id = z.string().regex(/^[a-f0-9]{24}$/i, "Invalid id");
const key = z.string().min(1).max(400);
const caseId = z.string().min(1).max(80);
const schema = z.discriminatedUnion("action", [
  z.object({ action: z.literal("assign"), keys: z.array(key).min(1).max(3000), tester: id.nullable() }),
  z.object({ action: z.literal("clear"), key, caseId }),
  z
    .object({
      action: z.literal("result"),
      key,
      caseId,
      status: z.enum(["ok", "bug", "blocked", "skipped"]),
      note: z.string().trim().max(4000).default(""),
      tester: id.optional(),
      severity: z.enum(["critical", "major", "minor"]).default("major"),
      assignee: id.optional(),
    }),
]);

export const POST = route(async (req, { session }) => {
  const input = schema.parse(await body(req, z.unknown()));
  let out: Awaited<ReturnType<typeof recordResult>> | undefined;
  if (input.action === "assign") await assignTester(input.keys, input.tester, session);
  else if (input.action === "clear") await clearResult(input.key, input.caseId, session);
  else {
    if (input.status !== "ok" && input.note.length < 3)
      throw new z.ZodError([{ code: "custom", path: ["note"], message: input.status === "bug" ? "Write what went wrong." : "Write why, in a few words." }]);
    out = await recordResult(input, session);
  }
  publish({ type: "qa.changed", actor: session.uid });
  publish({ type: "product.changed", actor: session.uid });
  if (out?.task) {
    publish({ type: "task.changed", boardId: out.task.boardId, taskId: out.task.id, actor: session.uid });
    publish({ type: "board.changed", boardId: out.task.boardId, actor: session.uid });
  }
  return out ?? { ok: true };
});
