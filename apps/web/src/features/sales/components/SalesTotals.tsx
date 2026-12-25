"use client";

import { Card, formatMoney } from "@marunthagam/ui";
import type { SaleEstimate } from "../invoiceTotals";

function Row({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex justify-between gap-3 py-1 text-[13px] text-ink-3">
      <dt>{label}</dt>
      <dd className="font-mono tabular-nums text-ink">{value}</dd>
    </div>
  );
}

/** Live totals of the invoice being typed. The server's own figures replace them when it is posted. */
export function SalesTotals({ estimate: t, lineCount, wholesale }: { estimate: SaleEstimate; lineCount: number; wholesale: boolean }) {
  return (
    <Card data-testid="sales-estimate">
      <h2 className="mb-2.5 text-[14px] font-medium text-ink">Totals</h2>
      <dl>
        <Row label={`${lineCount} ${lineCount === 1 ? "line" : "lines"}`} value={`${t.qty} qty`} />
        {!wholesale && <Row label="Value at MRP" value={formatMoney(t.gross)} />}
        {!wholesale && <Row label="Less: discounts" value={formatMoney(t.discount)} />}
        <Row label="Additional charges" value={formatMoney(t.charges)} />
      </dl>
      <div className="mt-2 flex items-baseline justify-between gap-3 border-t border-line pt-3">
        <span className="text-[13.5px] font-medium text-ink">Estimated total</span>
        <span className={wholesale ? "text-[13.5px] text-ink-3" : "font-display text-[24px] font-semibold tabular-nums text-ink"} data-testid="sales-estimate-total">
          {wholesale ? "Worked out on posting" : formatMoney(t.total)}
        </span>
      </div>
      <p className="mt-1 text-[12px] text-ink-3">
        {wholesale ? "Each rate comes from the customer’s price list, else the batch’s PTR. GST and round-off are added on posting." : "The tax split, any GST on charges, TCS and round-off are set on posting."}
      </p>
    </Card>
  );
}
