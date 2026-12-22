import { z } from "zod";

/** The period filter of the login history (ADM-05). Either end may be empty; the API refuses a start after the end too. */
export const loginHistoryPeriod = z
  .object({ from: z.string(), to: z.string() })
  .refine((v) => !v.from || !v.to || v.from <= v.to, { path: ["to"], message: "The end date is before the start date." });
