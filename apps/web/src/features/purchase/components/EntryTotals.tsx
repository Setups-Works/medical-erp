"use client";

import { Card, cn, formatMoney } from "@meno/ui";
import { checkBillTotal, type EntryEstimate } from "../entryTotals";

function Row({ label, value, quiet, testId }: { label: string; value: string; quiet?: boolean; testId?: string }) {
  return (
    <div className={cn("flex justify-between gap-3 py-1 text-[13px]", quiet ? "text-ink-4" : "text-ink-3")}>
      <dt>{label}</dt>
      <dd className={cn("font-mono tabular-nums", !quiet && "text-ink")} data-testid={testId}>{value}</dd>
    </div>
  );
}

/** Live totals of the bill being typed, and how they compare with the total printed on it. The server's own figures replace them on save. */
export function EntryTotals({ estimate: t, lineCount, billTotal }: { estimate: EntryEstimate; lineCount: number; billTotal: string }) {
  const check = checkBillTotal(billTotal, t.total);
  return (
    <Card data-testid="purchase-estimate">
      <h2 className="mb-2.5 text-[14px] font-medium text-ink">Totals</h2>
      <dl>
        <Row label={`Gross · ${lineCount} ${lineCount === 1 ? "line" : "lines"}, ${t.qty} qty + ${t.free} free`} value={formatMoney(t.gross)} />
        <Row label="Less: scheme and trade discount" value={formatMoney(t.discount)} />
        <Row label="Taxable value" value={formatMoney(t.taxable)} testId="estimate-taxable" />
        {t.rates.map((r) => <Row key={r.rate} quiet label={`GST ${r.rate}% on ${formatMoney(r.taxable)}`} value={formatMoney(r.gst)} />)}
        <Row label="GST" value={t.complete ? formatMoney(t.gst) : "Worked out on save"} />
        <Row label="Freight and other charges" value={formatMoney(t.charges)} />
      </dl>
      <div className="mt-2 flex items-baseline justify-between gap-3 border-t border-line pt-3">
        <span className="text-[13.5px] font-medium text-ink">{t.complete ? "Estimated total" : "Total before missing GST"}</span>
        <span className="font-display text-[24px] font-semibold tabular-nums text-ink" data-testid="estimate-total">{formatMoney(t.total)}</span>
      </div>
      <p className="mt-1 text-[12px] text-ink-3">The tax split, round-off and final total are set when you save.</p>
      {lineCount > 0 && t.complete && (
        <p role="status" className={cn("mt-2 text-[12.5px]", check.state === "match" ? "text-success" : check.state === "empty" ? "text-ink-3" : "text-critical")} data-testid="bill-check">
          {check.state === "empty" && "Type the supplier's bill total to check the lines."}
          {check.state === "invalid" && "Enter the bill total in rupees, up to 2 decimals."}
          {check.state === "match" && "Matches the supplier's bill."}
          {check.state === "differs" && `Differs from the supplier's bill by ${formatMoney(check.by)}.`}
        </p>
      )}
    </Card>
  );
}
