import { z } from "zod";
import { body, requireAdmin, route } from "@/lib/api";
import { publish } from "@/lib/events";
import { makeAccounts, qaLogins } from "@/lib/qa-account";
import { qaApi } from "@/lib/qa-send";

/** The shared staging sign-ins. Made-up businesses only, so the whole team may see them. */
export const GET = route(async () => ({ api: qaApi(), ...(await qaLogins()) }));

export const POST = route(async (req, { session }) => {
  const { again } = await body(req, z.object({ again: z.boolean() }));
  if (again) requireAdmin(session);
  const failed = await makeAccounts(again, session);
  publish({ type: "qa.changed", actor: session.uid });
  return { failed };
});
