import type { Tint } from "@marunthagam/ui";

export const REASON: Record<string, { label: string; tint: Tint }> = {
  SHORT_EXPIRY: { label: "Short expiry", tint: "amber" },
  NON_MOVING: { label: "Not selling", tint: "slate" },
};

/** One sentence that says why the stock is offered and where it goes. */
export function reasonText(s: { reason?: string; toWarehouse?: boolean; toBranchName?: string; soldPerDayTo?: string; daysToExpiry?: number }, nonMovingDays: number): string {
  const why = s.reason === "SHORT_EXPIRY" ? `Expires in ${s.daysToExpiry ?? 0} days and is not selling fast enough here.` : `Has not sold here for ${nonMovingDays} days.`;
  const where = s.toWarehouse ? "No branch sells it, so it goes back to the warehouse." : `${s.toBranchName} sells about ${s.soldPerDayTo} a day and is short of it.`;
  return `${why} ${where}`;
}
