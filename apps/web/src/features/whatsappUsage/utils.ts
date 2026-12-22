export const STATUS_LABEL: Record<string, string> = { DRAFT: "Draft", PENDING: "Waiting for Meta", APPROVED: "Approved", REJECTED: "Rejected", PAUSED: "Paused", SENT: "Sent", FAILED: "Failed", BLOCKED: "Stopped by the cap" };
export const STATUS_TINT: Record<string, "green" | "amber" | "red" | "slate" | "blue"> = { DRAFT: "slate", PENDING: "amber", APPROVED: "green", REJECTED: "red", PAUSED: "amber", SENT: "green", FAILED: "red", BLOCKED: "amber" };

/** The last {count} months as YYYY-MM, this month first (the API accepts up to five years back). */
export function recentMonths(count: number): string[] {
  const out: string[] = [];
  const d = new Date();
  d.setDate(1);
  for (let i = 0; i < count; i += 1) {
    out.push(`${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`);
    d.setMonth(d.getMonth() - 1);
  }
  return out;
}

export const todayIso = (): string => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
};
