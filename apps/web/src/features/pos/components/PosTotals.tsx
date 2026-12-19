"use client";

import type { PosTotals as Totals } from "@meno/api-client";
import { formatMoney } from "@meno/ui";

/** PRC-14: every part on its own row, never merged. */
const ROWS = [
  ["subTotal", "Sub total"],
  ["itemDiscount", "Item discount"],
  ["billDiscount", "Bill discount"],
  ["taxable", "Taxable value"],
  ["cgst", "CGST"],
  ["sgst", "SGST"],
  ["igst", "IGST"],
  ["cess", "Cess"],
  ["roundOff", "Round off"],
] as const;

export function PosTotals({ totals }: { totals: Totals | undefined }) {
  return (
    <dl className="flex flex-col gap-1 rounded-panel border border-line bg-raised p-3 text-[13px]" aria-label="Bill totals" data-testid="pos-totals">
      {ROWS.map(([key, label]) => (
        <div key={key} className="flex justify-between gap-4">
          <dt className="text-ink-3">{label}</dt>
          <dd className="font-mono tabular-nums text-ink" data-testid={`pos-total-${key}`}>{totals ? formatMoney(totals[key]) : "—"}</dd>
        </div>
      ))}
      <div className="mt-1 flex justify-between gap-4 border-t border-line pt-2 text-[18px] font-semibold">
        <dt className="text-ink">Grand total</dt>
        <dd className="font-mono tabular-nums text-ink" aria-live="polite" data-testid="pos-total-grand">{totals ? formatMoney(totals.grandTotal) : "—"}</dd>
      </div>
    </dl>
  );
}
