import { route } from "@/lib/api";
import { qaTarget } from "@/lib/qa";

/** GET /api/qa/target?key=… : one page, endpoint or flow with the steps of every check. */
export const GET = route(async (req) => qaTarget(new URL(req.url).searchParams.get("key") ?? ""));
