"use client";

import type { PosTotals as Totals } from "@marunthagam/api-client";
import { formatMoney } from "@marunthagam/ui";

/** PRC-14: every part on its own row, never merged. Offers, services, IGST and cess only show when the bill has them. */
const ROWS = [
  ["subTotal", "Sub total"],
  ["itemDiscount", "Item discount"],
  ["offerDiscount", "Offers"],
  ["billDiscount", "Bill discount"],
  ["services", "Services"],
  ["taxable", "Taxable value"],
  ["cgst", "CGST"],
  ["sgst", "SGST"],
  ["igst", "IGST"],
  ["cess", "Cess"],
  ["roundOff", "Round off"],
] as const;
const WHEN_CHARGED = new Set<string>(["offerDiscount", "services", "igst", "cess"]);

export function PosTotals({ totals, lineCount }: { totals: Totals | undefined; lineCount: number }) {
  return (
    <dl className="flex flex-col gap-0.5 text-[13px]" aria-label="Bill totals" data-testid="pos-totals">
      {ROWS.filter(([key]) => !WHEN_CHARGED.has(key) || /[1-9]/.test(totals?.[key] ?? "")).map(([key, label]) => (
        <div key={key} className="flex justify-between gap-4">
          <dt className="text-ink-3">
            {label}
            {key === "subTotal" && lineCount > 0 && ` · ${lineCount} ${lineCount === 1 ? "line" : "lines"}`}
          </dt>
          <dd className="tabular-nums text-ink-2" data-testid={`pos-total-${key}`}>{totals ? formatMoney(totals[key]) : "—"}</dd>
        </div>
      ))}
      <div className="mt-2 flex items-baseline justify-between gap-4 border-t border-line-2 pt-2.5">
        <dt className="text-[13px] text-ink-3">Amount to pay</dt>
        <dd className="font-mono text-[28px] leading-none font-semibold tracking-[-0.03em] tabular-nums text-ink" aria-live="polite" data-testid="pos-total-grand">{totals ? formatMoney(totals.grandTotal) : "—"}</dd>
      </div>
    </dl>
  );
}
