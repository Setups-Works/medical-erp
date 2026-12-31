"use client";

import type { RateChangeLine, RateChangeTotals } from "@marunthagam/api-client";
import { Badge, formatCount, formatMoney } from "@marunthagam/ui";
import { formatQty } from "@/features/inventory/utils";
import { changeStatusBadge, rateMoveText } from "../utils";

/**
 * The before / after report of a GST rate change, one block per HSN: the rate move, what the change does to it, and
 * the impact to check (active medicines whose HSN begins with the code, their stock at cost, open purchase orders).
 * Used by the preview and by a saved change. Totals count a medicine once even when two HSNs match it (preview).
 */
export function RateChangeReport({ lines, totals, rate, cess, testId }: { lines: readonly RateChangeLine[]; totals?: RateChangeTotals; rate?: string; cess?: string; testId: string }) {
  return (
    <div className="flex flex-col gap-3" data-testid={testId}>
      {totals && (
        <dl className="grid grid-cols-2 gap-2 sm:grid-cols-4" data-testid={`${testId}-totals`}>
          <Figure label="Medicines" value={formatCount(totals.medicineCount ?? 0)} />
          <Figure label="Stock value" value={formatMoney(totals.stockValue)} />
          <Figure label="Batches in stock" value={formatCount(totals.batchCount ?? 0)} />
          <Figure label="Open orders" value={formatCount(totals.openOrderCount ?? 0)} />
        </dl>
      )}
      <ul className="divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" aria-label="HSN codes in this change">
        {lines.map((l) => {
          const badge = changeStatusBadge(l.status);
          return (
            <li key={l.hsn} className="flex flex-col gap-1 px-3 py-2.5" data-testid="rate-change-line">
              <span className="flex flex-wrap items-center gap-2">
                <span className="font-mono text-[13.5px] font-medium text-ink">{l.hsn}</span>
                <Badge tint={badge.tint}>{badge.label}</Badge>
                <span className="ml-auto text-[13px] tabular-nums text-ink-2">{rateMoveText(l.oldRate, l.oldCess, rate, cess)}</span>
              </span>
              <span className="flex flex-wrap gap-x-3 gap-y-0.5 text-[12.5px] text-ink-3">
                <span>{medicinesText(l.medicineCount)}</span>
                <span className="tabular-nums">Stock {formatQty(l.stockQty) || "0"} · {formatMoney(l.stockValue)}</span>
                <span>{batchesText(l.batchCount)}</span>
                <span>{ordersText(l.openOrderCount)}</span>
              </span>
              {badge.hint && l.status !== "CHANGE" && l.status !== "NEW" && <span className="text-[12.5px] text-ink-2">{badge.hint}</span>}
            </li>
          );
        })}
      </ul>
    </div>
  );
}

function Figure({ label, value }: { label: string; value: React.ReactNode }) {
  return (
    <div className="rounded-ctl px-3 py-2 shadow-[inset_0_0_0_1px_var(--line)]">
      <dt className="text-[12px] text-ink-3">{label}</dt>
      <dd className="text-[15px] font-medium tabular-nums text-ink">{value}</dd>
    </div>
  );
}

const plural = (n: number | undefined, one: string, many: string) => `${formatCount(n ?? 0)} ${(n ?? 0) === 1 ? one : many}`;
const medicinesText = (n: number | undefined) => plural(n, "medicine", "medicines");
/** Batches still in stock: their printed MRP may need checking after the change (MRP relabelling is not decided yet). */
const batchesText = (n: number | undefined) => `${plural(n, "batch", "batches")} to check labels`;
const ordersText = (n: number | undefined) => plural(n, "open order", "open orders");
