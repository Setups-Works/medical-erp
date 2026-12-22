/**
 * Period lock (PLT-23): mirrors PeriodLockService. A range runs from a day to a day not after today, at most maxDays days; a note up to 200 characters; an unlock needs a
 * reason of 3 to 200 characters. Dates are yyyy-MM-dd.
 */
import { z } from "zod";

export const LOCK_NOTE_MAX = 200;
export const UNLOCK_REASON_MIN = 3;
export const UNLOCK_REASON_MAX = 200;

export const periodLockForm = z.object({
  companyId: z.string().min(1, "Choose the company."),
  fromDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/, "Choose the first day."),
  toDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/, "Choose the last day."),
  note: z.string().trim().max(LOCK_NOTE_MAX, `Use up to ${LOCK_NOTE_MAX} characters.`),
});
export type PeriodLockForm = z.input<typeof periodLockForm>;

export const periodUnlockForm = z.object({ reason: z.string().trim().min(UNLOCK_REASON_MIN, `Say why, in at least ${UNLOCK_REASON_MIN} characters.`).max(UNLOCK_REASON_MAX, `Use up to ${UNLOCK_REASON_MAX} characters.`) });

/** The first problem with a range given today and the longest allowed range, or undefined. */
export function lockRangeProblem(from: string, to: string, today: string, maxDays: number): string | undefined {
  if (from > to) return "The first day can't be after the last day.";
  if (to > today) return "You can lock up to today, not a future day.";
  const days = Math.round((Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / 86_400_000) + 1;
  if (maxDays > 0 && days > maxDays) return `Lock at most ${maxDays} days at a time.`;
  return undefined;
}

/** The first and last day of a month (yyyy-MM) as yyyy-MM-dd. */
export function monthRange(month: string): { from: string; to: string } {
  const [y = 0, m = 1] = month.split("-").map(Number);
  const last = new Date(Date.UTC(y, m, 0)).getUTCDate();
  return { from: `${month}-01`, to: `${month}-${String(last).padStart(2, "0")}` };
}
