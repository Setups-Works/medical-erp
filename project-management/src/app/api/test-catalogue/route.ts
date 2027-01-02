import { route } from "@/lib/api";
import { qaCatalogue } from "@/lib/qa";

/** Everything that can be tested. Changes only with a deployment, so it is kept apart from the live results (/api/qa). */
export const GET = route(async () => qaCatalogue());
