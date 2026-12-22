/** Posting rules (ACX-17): mirrors PostingRuleService. A rule names a part of a document, a ledger of the chart and a start day that is today or later (at most a year ahead). */
import { z } from "zod";

export const POSTING_MAX_DAYS_AHEAD = 366;

export const postingRuleForm = z.object({
  ledgerCode: z.string().min(1, "Choose a ledger."),
  effectiveFrom: z.string().regex(/^\d{4}-\d{2}-\d{2}$/, "Choose the day it starts."),
});
export type PostingRuleForm = z.input<typeof postingRuleForm>;

/** Whether a start day is allowed, given today (both yyyy-MM-dd): not in the past and at most a year ahead. */
export function postingStartProblem(from: string, today: string): string | undefined {
  if (from < today) return "A rule starts today or later; posted vouchers never change.";
  const limit = new Date(`${today}T00:00:00Z`);
  limit.setUTCDate(limit.getUTCDate() + POSTING_MAX_DAYS_AHEAD);
  if (from > limit.toISOString().slice(0, 10)) return "A rule can start at most a year from now.";
  return undefined;
}
