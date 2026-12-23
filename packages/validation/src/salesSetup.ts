/** A wholesale customer's own commission % (PTY-28). Mirrors CustomerSalesSetupService: empty = the master's percent. */
import { z } from "zod";
import { COMMISSION_MESSAGE, COMMISSION_PATTERN } from "./documentMasters";

const percent = z
  .string()
  .trim()
  .refine((v) => v === "" || (COMMISSION_PATTERN.test(v) && Number(v) <= 100), COMMISSION_MESSAGE);

export const salesSetupForm = z.object({
  rateLevel: z.string(),
  routeId: z.string(),
  salesmanId: z.string(),
  salesmanCommissionPercent: percent,
  agentId: z.string(),
  agentCommissionPercent: percent,
});
export type SalesSetupValues = z.infer<typeof salesSetupForm>;
