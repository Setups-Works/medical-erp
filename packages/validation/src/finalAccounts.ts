/** Final accounts (ACX-07): the period must run forward; the longest period comes from the API (400 FINAL_ACCOUNTS_RANGE_TOO_LARGE). */
import { z } from "zod";

export const finalAccountsPeriod = z.object({ from: z.string(), to: z.string() }).refine((v) => !v.from || !v.to || v.from <= v.to, { message: "The start date must be on or before the end date.", path: ["from"] });
