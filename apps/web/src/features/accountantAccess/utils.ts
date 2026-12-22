export const STATUS_LABEL: Record<string, string> = { INVITED: "Invited", INVITE_EXPIRED: "Invitation expired", ACTIVE: "Active", ENDED: "Ended: last day passed", REVOKED: "Access ended" };
export const STATUS_TINT: Record<string, "amber" | "green" | "slate" | "red"> = { INVITED: "amber", INVITE_EXPIRED: "red", ACTIVE: "green", ENDED: "slate", REVOKED: "slate" };

/** Today plus {days} as YYYY-MM-DD in the browser's day (the API checks the limits in India time). */
export function plusDays(days: number): string {
  const d = new Date();
  d.setDate(d.getDate() + days);
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}
