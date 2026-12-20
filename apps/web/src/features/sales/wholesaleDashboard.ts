import type { useWholesaleDashboard } from "./queries";

/** The Wholesale dashboard answer (GET /api/v1/dashboard/wholesale), typed from the generated client. */
export type WholesaleDashboardData = NonNullable<ReturnType<typeof useWholesaleDashboard>["data"]>;
export type WholesaleReceivables = NonNullable<WholesaleDashboardData["receivables"]>;
export type WholesaleCreditBreaches = NonNullable<WholesaleDashboardData["creditBreaches"]>;
export type WholesaleSalesmanRow = NonNullable<WholesaleDashboardData["salesmen"]>[number];
export type WholesaleCount = NonNullable<WholesaleDashboardData["orderStatuses"]>[number];

/** Bar width in whole percent of the largest value (at least 2 when above zero). Display only: the figures are the server's text. */
export function relativeWidths(values: readonly (string | null | undefined)[]): number[] {
  const numbers = values.map((v) => (Number.isFinite(Number(v)) && Number(v) > 0 ? Number(v) : 0));
  const max = Math.max(0, ...numbers);
  return numbers.map((n) => (n === 0 ? 0 : Math.max(2, Math.round((n / max) * 100))));
}

/** Bar width of a share the server already worked out ("64.58"), 0 to 100. */
export function shareWidth(pct: string | null | undefined): number {
  const n = Number(pct);
  return Number.isFinite(n) ? Math.max(0, Math.min(100, n)) : 0;
}

/** "64.58" becomes "64.58%". Text work only: the share is the server's. */
export function shareText(pct: string | null | undefined): string {
  return pct == null || pct === "" ? "" : `${pct}%`;
}
