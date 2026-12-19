"use client";

import type { PosLineColumn } from "@meno/validation";
import { Badge, formatDate, formatMoney } from "@meno/ui";
import { POS_COLUMN_OPTIONS } from "../columns";

export type PosLine = {
  id: string;
  itemName: string;
  pack: string;
  manufacturer?: string | null;
  hsn?: string | null;
  schedule?: string | null;
  batch?: string | null;
  expiry?: string | null;
  quantity: string;
  mrp?: string | null;
  discountPercent?: string | null;
  discountAmount?: string | null;
  taxable?: string | null;
  gstPercent?: string | null;
  gstAmount?: string | null;
  amount: string;
};

type Props = {
  lines: PosLine[];
  visibleLineColumns: PosLineColumn[];
};

const OPTIONAL = new Set(POS_COLUMN_OPTIONS.map(({ value }) => value));

export function PosLineGrid({ lines, visibleLineColumns }: Props) {
  const visible = new Set(visibleLineColumns.filter((column) => OPTIONAL.has(column)));
  const optionalCellClass = "hidden lg:table-cell";
  const optionalMetadataClass = "hidden lg:block";
  const optionalValueColumns = ["MRP", "DISCOUNT", "TAXABLE", "GST"] as const;
  const shown = (column: PosLineColumn) => visible.has(column);
  const emptyColumnCount = 4 + optionalValueColumns.filter(shown).length;

  return (
    <section aria-label="Bill lines" className="overflow-hidden rounded-panel border border-line bg-raised" data-testid="pos-lines">
      <div className="overflow-x-auto">
        <table className="w-full table-fixed text-left text-[12px] lg:min-w-[950px]">
          <caption className="sr-only">Items in the current bill</caption>
          <thead className="bg-side text-[11px] font-medium text-ink-3">
            <tr>
              <th scope="col" className="w-[36%] px-2 py-2 sm:px-3">Item</th>
              <th scope="col" className="w-[22%] px-2 py-2 sm:px-3">Batch · expiry</th>
              <th scope="col" className="w-[12%] px-2 py-2 text-right sm:px-3">Qty</th>
              {shown("MRP") && <th scope="col" className={`${optionalCellClass} px-2 py-2 text-right`}>MRP</th>}
              {shown("DISCOUNT") && <th scope="col" className={`${optionalCellClass} px-2 py-2 text-right`}>Disc % / ₹</th>}
              {shown("TAXABLE") && <th scope="col" className={`${optionalCellClass} px-2 py-2 text-right`}>Taxable</th>}
              {shown("GST") && <th scope="col" className={`${optionalCellClass} px-2 py-2 text-right`}>GST % / ₹</th>}
              <th scope="col" className="w-[30%] px-2 py-2 text-right sm:px-3 lg:w-auto">Amount</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-line">
            {lines.length === 0 ? (
              <tr>
                <td colSpan={emptyColumnCount} className="px-3 py-8 text-center text-[13px] text-ink-3">
                  No items in this bill yet.
                </td>
              </tr>
            ) : lines.map((line) => (
              <tr key={line.id} data-testid="pos-line">
                <td className="break-words px-2 py-2 align-top sm:px-3">
                  <span className="block font-medium text-ink">{line.itemName}</span>
                  <span className="block text-[11px] text-ink-3">{line.pack || "Pack not recorded"}</span>
                  {shown("MANUFACTURER") && line.manufacturer && (
                    <span className={`${optionalMetadataClass} text-[11px] text-ink-3`}>{line.manufacturer}</span>
                  )}
                  <span className="flex flex-wrap items-center gap-1">
                    {shown("HSN") && line.hsn && <span className={`${optionalMetadataClass} font-mono text-[11px] text-ink-3`}>HSN {line.hsn}</span>}
                    {shown("SCHEDULE") && line.schedule && <span className={`${optionalMetadataClass} w-fit`}><Badge tint={scheduleTint(line.schedule)}>{line.schedule}</Badge></span>}
                  </span>
                </td>
                <td className="break-words px-2 py-2 align-top sm:px-3">
                  <span className="block font-mono text-[11px] text-ink">{line.batch || "—"}</span>
                  <span className="block text-[11px] text-ink-3">{line.expiry ? formatDate(line.expiry) : "—"}</span>
                </td>
                <td className="px-2 py-2 text-right align-top font-mono tabular-nums sm:px-3">{line.quantity}</td>
                {shown("MRP") && <td className={`${optionalCellClass} px-2 py-2 text-right align-top font-mono tabular-nums`}>{money(line.mrp)}</td>}
                {shown("DISCOUNT") && <td className={`${optionalCellClass} px-2 py-2 text-right align-top font-mono tabular-nums`}>{percentAndMoney(line.discountPercent, line.discountAmount)}</td>}
                {shown("TAXABLE") && <td className={`${optionalCellClass} px-2 py-2 text-right align-top font-mono tabular-nums`}>{money(line.taxable)}</td>}
                {shown("GST") && <td className={`${optionalCellClass} px-2 py-2 text-right align-top font-mono tabular-nums`}>{percentAndMoney(line.gstPercent, line.gstAmount)}</td>}
                <td className="break-words px-2 py-2 text-right align-top font-mono font-medium tabular-nums text-ink sm:px-3">{money(line.amount)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}

function money(value?: string | null) {
  return value == null ? "—" : formatMoney(value);
}

function percentAndMoney(percent?: string | null, amount?: string | null) {
  if (percent == null && amount == null) return "—";
  return `${percent == null ? "—" : `${percent}%`} · ${money(amount)}`;
}

function scheduleTint(schedule: string): "blue" | "violet" | "red" | "slate" {
  const code = schedule.trim().toUpperCase();
  if (code === "H") return "blue";
  if (code === "H1") return "violet";
  if (code === "X" || code === "NDPS") return "red";
  return "slate";
}
