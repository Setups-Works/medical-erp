"use client";

import { useRef } from "react";
import type { UseFormReturn } from "react-hook-form";
import type { ItemDetail } from "@marunthagam/api-client";
import { Button, Icon, Input, cn, formatMoney, moveInGrid } from "@marunthagam/ui";
import type { PurchaseEntryForm } from "@marunthagam/validation";
import type { LineEstimate } from "../entryTotals";

const CELLS = [
  { field: "batchNo", label: "Batch", width: "w-24", text: true, placeholder: "Batch no." },
  { field: "expiry", label: "Expiry", width: "w-[84px]", text: true, placeholder: "MM/YYYY" },
  { field: "qty", label: "Qty", width: "w-16" },
  { field: "freeQty", label: "Free", width: "w-14" },
  { field: "mrp", label: "MRP", width: "w-20" },
  { field: "rate", label: "Rate", width: "w-20" },
  { field: "schemePct", label: "Scheme %", width: "w-14" },
  { field: "discountPct", label: "Disc %", width: "w-14" },
  { field: "cashDiscountPct", label: "Cash %", width: "w-14" },
  { field: "specialDiscountPct", label: "Spl %", width: "w-14" },
  { field: "ptr", label: "PTR", width: "w-20" },
  { field: "pts", label: "PTS", width: "w-20" },
  { field: "sellingRate", label: "Selling", width: "w-20" },
] as const satisfies readonly { field: keyof PurchaseEntryForm["lines"][number]; label: string; width: string; text?: boolean; placeholder?: string }[];

type Props = {
  form: UseFormReturn<PurchaseEntryForm>;
  rows: { id: string; itemId: string }[];
  estimates: LineEstimate[];
  gstRates: (string | undefined)[];
  items: Map<string, ItemDetail>;
  agreed: Map<string, string>;
  onRemove: (index: number) => void;
  /** Enter on the last cell: back to the medicine search. */
  onDone: () => void;
};

const th = "h-9 bg-side px-1.5 text-[12.5px] font-medium whitespace-nowrap text-ink-3";
const num = "text-right font-mono tabular-nums";

/**
 * The bill's lines as one dense table (counter PCs; phones get `PurchaseLineRow` cards). Enter goes to the next cell and,
 * after the last one, back to the medicine search; Shift+Enter goes back; ↑ ↓ change line; Ctrl+Delete removes the line.
 */
export function EntryLinesGrid({ form, rows, estimates, gstRates, items, agreed, onRemove, onDone }: Props) {
  const body = useRef<HTMLTableSectionElement>(null);
  const { errors } = form.formState;
  const lines = form.watch("lines");

  const onKeyDown = (e: React.KeyboardEvent<HTMLTableSectionElement>) => {
    const at = (e.target as HTMLElement).dataset.cell;
    if (!at) return;
    const [row, col] = at.split(":").map(Number) as [number, number];
    const move = moveInGrid({ row, col }, e.key, { shift: e.shiftKey, ctrl: e.ctrlKey || e.metaKey }, rows.length, CELLS.length);
    if (!move) return;
    e.preventDefault();
    if ("cell" in move) {
      const input = body.current?.querySelector<HTMLInputElement>(`[data-cell="${move.cell.row}:${move.cell.col}"]`);
      input?.focus();
      input?.select();
    } else if ("addRow" in move) onDone();
    else onRemove(move.removeRow);
  };

  const problems = rows.flatMap((r, i) =>
    CELLS.flatMap((c) => {
      const message = errors.lines?.[i]?.[c.field]?.message;
      return message ? [{ key: `${r.id}-${c.field}`, at: `Line ${i + 1}, ${c.label}:`, message }] : [];
    }),
  );

  return (
    <>
      <div className="overflow-x-auto border-t border-line">
        <table className="w-full border-collapse text-left text-[13px] text-ink" aria-label="Purchase lines">
          <thead className="border-b border-line">
            <tr>
              <th scope="col" className={cn(th, "pl-4")}>#</th>
              <th scope="col" className={th}>Item</th>
              <th scope="col" className={th}>HSN</th>
              {CELLS.map((c) => <th key={c.field} scope="col" className={cn(th, !("text" in c) && "text-right")}>{c.label}</th>)}
              <th scope="col" className={cn(th, "text-right")}>GST</th>
              <th scope="col" className={cn(th, "text-right")}>Taxable</th>
              <th scope="col" className={cn(th, "sticky right-10 border-l border-line text-right")}>Amount</th>
              <th scope="col" className={cn(th, "sticky right-0 w-10 min-w-10")}><span className="sr-only">Remove</span></th>
            </tr>
          </thead>
          <tbody ref={body} onKeyDown={onKeyDown} className="divide-y divide-line">
            {rows.map((r, i) => {
              const line = lines[i];
              const item = items.get(r.itemId);
              const limit = agreed.get(r.itemId);
              // Number() only compares two amounts to raise a flag; no amount is calculated from it.
              const above = Boolean(limit && line?.rate && Number(line.rate) > Number(limit));
              const name = line?.itemName ?? "";
              const about = [item?.packLabel, item?.manufacturerName].filter(Boolean).join(" · ");
              const est = estimates[i];
              return (
                <tr key={r.id} className="focus-within:bg-hover" data-testid="purchase-line">
                  <td className="pl-4 pr-1.5 font-mono text-[12px] text-ink-4 tabular-nums">{i + 1}</td>
                  <td className="min-w-44 max-w-64 px-1.5 py-2">
                    <span className="block font-medium break-words text-ink">{name}</span>
                    {about && <span className="block text-[12px] text-ink-3">{about}</span>}
                    {above && <span className="block text-[12px] text-critical" data-testid="rate-deviation">Above the agreed rate of {formatMoney(limit)}.</span>}
                  </td>
                  <td className="px-1.5 font-mono text-[12.5px] text-ink-3">{item?.hsnCode ?? "—"}</td>
                  {CELLS.map((c, k) => {
                    const error = errors.lines?.[i]?.[c.field]?.message;
                    return (
                      <td key={c.field} className="px-1 py-1.5">
                        <Input
                          data-cell={`${i}:${k}`}
                          data-testid={`line-${i}-${c.field}`}
                          aria-label={`${c.label}, line ${i + 1}, ${name}`}
                          aria-invalid={error ? true : undefined}
                          title={error}
                          placeholder={"placeholder" in c ? c.placeholder : undefined}
                          inputMode={"text" in c ? "text" : "decimal"}
                          autoComplete="off"
                          className={cn("h-8 px-2 font-mono text-[13px] tabular-nums", c.width, !("text" in c) && "ml-auto block text-right")}
                          {...form.register(`lines.${i}.${c.field}`)}
                        />
                      </td>
                    );
                  })}
                  <td className={cn("px-1.5 text-ink-3", num)}>{gstRates[i] === undefined ? "—" : `${gstRates[i]}%`}</td>
                  <td className={cn("px-1.5 text-ink-2", num)}>{formatMoney(est?.taxable ?? "0")}</td>
                  <td className={cn("sticky right-10 border-l border-line bg-raised px-2 font-medium", num)}>{formatMoney(est?.amount ?? "0")}</td>
                  <td className="sticky right-0 w-10 min-w-10 bg-raised px-1">
                    <Button variant="ghost" size="icon" tabIndex={-1} aria-label={`Remove ${name}`} onClick={() => onRemove(i)}><Icon name="x" /></Button>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
      {problems.length > 0 && (
        <ul role="alert" className="border-t border-line px-4 py-2.5 text-[12.5px] text-critical" data-testid="purchase-line-errors">
          {problems.map((p) => <li key={p.key}><span>{p.at}</span> <span>{p.message}</span></li>)}
        </ul>
      )}
    </>
  );
}
