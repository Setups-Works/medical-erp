import type { BranchFigures } from "@marunthagam/api-client";
import { d } from "@marunthagam/billing-engine";

export type BranchMetric = "sales" | "margin" | "stock" | "expiry";

type Metric = { value: BranchMetric; label: string; read: (r: BranchFigures) => string | null | undefined; note: (r: BranchFigures) => string };

const count = (n: number | undefined, one: string, many: string) => `${n ?? 0} ${n === 1 ? one : many}`;

export const BRANCH_METRICS: readonly Metric[] = [
  { value: "sales", label: "Sales", read: (r) => r.sales, note: (r) => count(r.bills, "bill", "bills") },
  { value: "margin", label: "Margin", read: (r) => r.margin, note: (r) => (r.marginPct == null ? "No known cost" : `${r.marginPct}% of value before GST`) },
  { value: "stock", label: "Stock value", read: (r) => r.stockValue, note: (r) => count(r.expiredBatches, "expired batch", "expired batches") },
  { value: "expiry", label: "Near-expiry value", read: (r) => r.nearExpiryValue, note: (r) => count(r.nearExpiryBatches, "batch", "batches") },
];

export const branchMetric = (value: BranchMetric): Metric => BRANCH_METRICS.find((m) => m.value === value) ?? BRANCH_METRICS[0]!;

/** Biggest first by the chosen figure, compared as exact decimals; a branch with no figure goes last. */
export function rankBranches(rows: readonly BranchFigures[], metric: BranchMetric): BranchFigures[] {
  const { read } = branchMetric(metric);
  return [...rows].sort((a, b) => {
    const x = read(a);
    const y = read(b);
    if (x == null || y == null) return (x == null ? 1 : 0) - (y == null ? 1 : 0);
    return d(y).comparedTo(d(x));
  });
}
