/**
 * The period of the Branch dashboard (DSH-06, RPT-10). The same two rules and messages as the API: From is not after To,
 * and the period is no longer than the limit the API answers with (meno.reporting.branches.max-range-days).
 */
import { z } from "zod";

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;
const DAY = 86_400_000;

export const BRANCH_RANGE_ORDER_MESSAGE = "The From date must be on or before the To date.";
export const branchRangeLengthMessage = (days: number) => `Choose a period of at most ${days} days.`;

export function branchPeriodFor(limits: { maxRangeDays?: number } = {}) {
  return z
    .object({ from: z.string().regex(ISO_DATE).or(z.literal("")), to: z.string().regex(ISO_DATE).or(z.literal("")) })
    .superRefine((v, ctx) => {
      if (!v.from || !v.to) return;
      if (v.from > v.to) {
        ctx.addIssue({ code: "custom", path: ["from"], message: BRANCH_RANGE_ORDER_MESSAGE });
      } else if (limits.maxRangeDays && (Date.parse(v.to) - Date.parse(v.from)) / DAY >= limits.maxRangeDays) {
        ctx.addIssue({ code: "custom", path: ["from"], message: branchRangeLengthMessage(limits.maxRangeDays) });
      }
    });
}
