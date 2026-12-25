"use client";

import { useRef } from "react";
import type { UseFormReturn } from "react-hook-form";
import type { ItemDetail } from "@marunthagam/api-client";
import { Button, Checkbox, Icon, Input, cn, formatMoney, moveInGrid } from "@marunthagam/ui";
import type { SalesInvoiceCreateValues } from "@marunthagam/validation";
import { packExpiry, qtyText, type BilledBatch } from "../invoiceTotals";

export const SALES_CELLS = [
  { field: "qty", label: "Qty", width: "w-20" },
  { field: "discountPct", label: "Disc %", width: "w-16" },
  { field: "cashDiscountPct", label: "Cash %", width: "w-16" },
  { field: "specialDiscountPct", label: "Spl %", width: "w-16" },
] as const;

export type SalesLinesProps = {
  form: UseFormReturn<SalesInvoiceCreateValues>;
  rows: { id: string; itemId: string; batchId: string }[];
  picked: Readonly<Record<string, BilledBatch>>;
  items: Map<string, ItemDetail>;
  gstOf: (itemId: string) => string | undefined;
  /** Per line, why it asks for more than the batch holds; "" when it fits. */
  short: string[];
  amounts: string[];
  /** The customer's usual discounts, used by the server for a blank cell. */
  usual: { discountPct?: string; cashDiscountPct?: string; specialDiscountPct?: string };
  onRemove: (index: number) => void;
  /** Enter on the last cell: back to the medicine search. */
  onDone: () => void;
};

const th = "h-9 bg-side px-1.5 text-[12.5px] font-medium whitespace-nowrap text-ink-3";
const num = "text-right font-mono tabular-nums";

/**
 * The invoice's lines as one dense table, the twin of the purchase `EntryLinesGrid` (phones get `SalesLineCard`). Enter goes to
 * the next cell and, after the last one, back to the medicine search; ↑ ↓ change line; Ctrl+Delete removes the line.
 */
export function SalesLinesGrid({ form, rows, picked, items, gstOf, short, amounts, usual, onRemove, onDone }: SalesLinesProps) {
  const body = useRef<HTMLTableSectionElement>(null);
  const { errors } = form.formState;

  const onKeyDown = (e: React.KeyboardEvent<HTMLTableSectionElement>) => {
    const at = (e.target as HTMLElement).dataset.cell;
    if (!at) return;
    const [row, col] = at.split(":").map(Number) as [number, number];
    const move = moveInGrid({ row, col }, e.key, { shift: e.shiftKey, ctrl: e.ctrlKey || e.metaKey }, rows.length, SALES_CELLS.length);
    if (!move) return;
    e.preventDefault();
    if ("cell" in move) {
      const input = body.current?.querySelector<HTMLInputElement>(`[data-cell="${move.cell.row}:${move.cell.col}"]`);
      input?.focus();
      input?.select();
    } else if ("addRow" in move) onDone();
    else onRemove(move.removeRow);
  };

  const errorAt = (i: number, field: (typeof SALES_CELLS)[number]["field"]) => errors.lines?.[i]?.[field]?.message ?? (field === "qty" ? short[i] || undefined : undefined);
  const problems = rows.flatMap((r, i) =>
    SALES_CELLS.flatMap((c) => {
      const message = errorAt(i, c.field);
      return message ? [{ key: `${r.id}-${c.field}`, at: `Line ${i + 1}, ${c.label}:`, message }] : [];
    }),
  );

  return (
    <>
      <div className="overflow-x-auto border-t border-line">
        <table className="w-full border-collapse text-left text-[13px] text-ink" aria-label="Invoice lines">
          <thead className="border-b border-line">
            <tr>
              <th scope="col" className={cn(th, "pl-4")}>#</th>
              <th scope="col" className={th}>Item</th>
              <th scope="col" className={th}>HSN</th>
              <th scope="col" className={th}>Batch</th>
              <th scope="col" className={th}>Expiry</th>
              <th scope="col" className={cn(th, "text-right")}>Stock</th>
              <th scope="col" className={cn(th, "text-right")}>MRP</th>
              {SALES_CELLS.map((c) => <th key={c.field} scope="col" className={cn(th, "text-right")}>{c.label}</th>)}
              <th scope="col" className={cn(th, "text-right")}>GST</th>
              <th scope="col" className={cn(th, "text-center")} title="Replaces returned goods: prints under Add replacement">Replacement</th>
              <th scope="col" className={cn(th, "sticky right-10 border-l border-line text-right")}>Amount</th>
              <th scope="col" className={cn(th, "sticky right-0 w-10 min-w-10")}><span className="sr-only">Remove</span></th>
            </tr>
          </thead>
          <tbody ref={body} onKeyDown={onKeyDown} className="divide-y divide-line">
            {rows.map((r, i) => {
              const batch = picked[r.batchId];
              const item = items.get(r.itemId);
              const name = batch?.itemName ?? "";
              const about = [item?.packLabel, item?.manufacturerName].filter(Boolean).join(" · ");
              const gst = gstOf(r.itemId);
              return (
                <tr key={r.id} className="focus-within:bg-hover" data-testid="sales-line">
                  <td className="pr-1.5 pl-4 font-mono text-[12px] text-ink-4 tabular-nums">{i + 1}</td>
                  <td className="min-w-44 max-w-64 px-1.5 py-2">
                    <span className="block font-medium break-words text-ink">{name}</span>
                    {about && <span className="block text-[12px] text-ink-3">{about}</span>}
                  </td>
                  <td className="px-1.5 font-mono text-[12.5px] text-ink-3">{item?.hsnCode ?? "—"}</td>
                  <td className="px-1.5 font-mono text-[12.5px] whitespace-nowrap">{batch?.batchNo}</td>
                  <td className="px-1.5 font-mono text-[12.5px]">{packExpiry(batch?.expiryDate)}</td>
                  <td className={cn("px-1.5 text-ink-3", num)}>{qtyText(batch?.onHand)}</td>
                  <td className={cn("px-1.5", num)}>{formatMoney(batch?.mrp)}</td>
                  {SALES_CELLS.map((c, k) => {
                    const error = errorAt(i, c.field);
                    return (
                      <td key={c.field} className="px-1 py-1.5">
                        <Input
                          data-cell={`${i}:${k}`}
                          data-testid={`line-${i}-${c.field}`}
                          aria-label={`${c.label}, line ${i + 1}, ${name}`}
                          aria-invalid={error ? true : undefined}
                          title={error}
                          placeholder={c.field === "qty" ? undefined : usual[c.field]}
                          inputMode="decimal"
                          autoComplete="off"
                          className={cn("ml-auto block h-8 px-2 text-right font-mono text-[13px] tabular-nums", c.width)}
                          {...form.register(`lines.${i}.${c.field}`)}
                        />
                      </td>
                    );
                  })}
                  <td className={cn("px-1.5 text-ink-3", num)}>{gst === undefined ? "—" : `${gst}%`}</td>
                  <td className="px-1.5 text-center">
                    <Checkbox aria-label={`Replaces returned goods, line ${i + 1}, ${name}`} {...form.register(`lines.${i}.replacement`)} data-testid="line-replacement" />
                  </td>
                  <td className={cn("sticky right-10 border-l border-line bg-raised px-2 font-medium", num)}>{amounts[i] ? formatMoney(amounts[i]) : "—"}</td>
                  <td className="sticky right-0 w-10 min-w-10 bg-raised px-1">
                    <Button type="button" variant="ghost" size="icon" tabIndex={-1} aria-label={`Remove ${name}`} onClick={() => onRemove(i)}><Icon name="x" /></Button>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
      {problems.length > 0 && (
        <ul role="alert" className="border-t border-line px-4 py-2.5 text-[12.5px] text-critical" data-testid="sales-line-errors">
          {problems.map((p) => <li key={p.key}><span>{p.at}</span> <span>{p.message}</span></li>)}
        </ul>
      )}
    </>
  );
}
