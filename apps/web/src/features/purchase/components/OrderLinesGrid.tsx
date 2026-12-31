"use client";

import { useRef } from "react";
import { useWatch, type FieldArrayWithId, type UseFormReturn } from "react-hook-form";
import { useKeyText, Button, Icon, Input, formatMoney, moveInGrid } from "@marunthagam/ui";
import type { PurchaseOrderForm, PurchaseOrderValues } from "@marunthagam/validation";
import { lineAmount } from "../utils";

type Form = UseFormReturn<PurchaseOrderForm, unknown, PurchaseOrderValues>;
type Field = FieldArrayWithId<PurchaseOrderForm, "lines", "id">;

const GRID = "md:grid-cols-[2.5rem_minmax(0,1fr)_7rem_8rem_8rem_2.5rem]";
/** Qty and rate are the two fields the keyboard moves between (the medicine and the amount are text). */
const COLS = 2;

/**
 * The medicine lines of a purchase order, built for the keyboard like the DocumentGrid pattern (Enter next field, on the
 * last field of the last line it asks for another medicine; Shift+Enter back; ↑ ↓ line; Ctrl+Delete removes the line;
 * movement is `moveInGrid`). The amount of a line and the subtotal come from billing-engine (decimal.js) via `lineAmount`.
 * Two lines per row under 768 px.
 */
export function OrderLinesGrid({ form, fields, onRemove, onNeedAnother, disabled }: { form: Form; fields: Field[]; onRemove: (index: number) => void; onNeedAnother: () => void; disabled?: boolean }) {
  const keyText = useKeyText();
  const body = useRef<HTMLDivElement>(null);
  const lines = useWatch({ control: form.control, name: "lines" });
  const errors = form.formState.errors.lines;

  const focusCell = (row: number, col: number) => {
    const el = body.current?.querySelector<HTMLInputElement>(`[data-cell="${row}:${col}"]`);
    el?.focus();
    el?.select();
  };

  const onKeyDown = (e: React.KeyboardEvent<HTMLDivElement>) => {
    const t = e.target as HTMLElement;
    const cell = t.getAttribute("data-cell");
    if (e.defaultPrevented || disabled || !cell || !(t instanceof HTMLInputElement)) return;
    const [row, col] = cell.split(":").map(Number) as [number, number];
    const move = moveInGrid({ row, col }, e.key, { shift: e.shiftKey, ctrl: e.ctrlKey || e.metaKey }, fields.length, COLS);
    if (!move) return;
    e.preventDefault();
    if ("cell" in move) focusCell(move.cell.row, move.cell.col);
    else if ("addRow" in move) onNeedAnother();
    else {
      onRemove(move.removeRow);
      requestAnimationFrame(() => focusCell(Math.max(0, Math.min(move.removeRow, fields.length - 2)), col));
    }
  };

  return (
    <div className="flex flex-col gap-2" data-testid="po-lines">
      <div className="overflow-hidden rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
        <div className={`hidden gap-3 border-b border-line bg-side px-3 py-2 text-[12.5px] font-medium text-ink-3 md:grid ${GRID}`} aria-hidden="true">
          <span className="text-right">#</span>
          <span>Medicine</span>
          <span className="text-right">Quantity</span>
          <span className="text-right">Rate (₹)</span>
          <span className="text-right">Amount</span>
          <span />
        </div>
        <div ref={body} onKeyDown={onKeyDown} role="list" aria-label="Medicines on the order" className="flex flex-col divide-y divide-line">
          {fields.length === 0 && (
            <p className="px-4 py-8 text-center text-[13.5px] text-ink-3" data-testid="po-lines-empty">
              No medicines yet. Search one above and press Enter.
            </p>
          )}
          {fields.map((f, i) => {
            const line = lines?.[i];
            const amount = line ? lineAmount(line.qty ?? "", line.rate ?? "") : "";
            const qtyError = errors?.[i]?.qty?.message;
            const rateError = errors?.[i]?.rate?.message;
            const itemError = errors?.[i]?.itemId?.message;
            const name = line?.itemName || f.itemName;
            return (
              <div key={f.id} role="listitem" className="px-3 py-2 focus-within:bg-hover" data-testid="po-line">
                <div className={`grid grid-cols-2 items-start gap-x-3 gap-y-1 md:items-center ${GRID}`}>
                  <span className="hidden text-right font-mono text-[12px] text-ink-3 tabular-nums md:block">{i + 1}</span>
                  <span className="col-span-2 min-w-0 text-[13.5px] font-medium text-ink md:col-span-1" data-testid="po-line-name">
                    <span className="mr-2 font-mono text-[12px] font-normal text-ink-3 md:hidden">{i + 1}.</span>
                    {name}
                  </span>
                  <label className="flex flex-col gap-1 md:block">
                    <span className="text-[12px] text-ink-3 md:sr-only">Quantity</span>
                    <Input
                      {...form.register(`lines.${i}.qty`)}
                      data-cell={`${i}:0`}
                      data-testid="po-qty"
                      aria-label={`Quantity of ${name}`}
                      aria-invalid={qtyError ? true : undefined}
                      inputMode="decimal"
                      autoComplete="off"
                      maxLength={9}
                      disabled={disabled}
                      className="text-right font-mono tabular-nums"
                    />
                  </label>
                  <label className="flex flex-col gap-1 md:block">
                    <span className="text-[12px] text-ink-3 md:sr-only">Rate (₹)</span>
                    <Input
                      {...form.register(`lines.${i}.rate`)}
                      data-cell={`${i}:1`}
                      data-testid="po-rate"
                      aria-label={`Rate of ${name}`}
                      aria-invalid={rateError ? true : undefined}
                      inputMode="decimal"
                      autoComplete="off"
                      maxLength={11}
                      disabled={disabled}
                      className="text-right font-mono tabular-nums"
                    />
                  </label>
                  <span className="col-span-2 flex items-center justify-between gap-2 md:col-span-1 md:justify-end">
                    <span className="text-[12px] text-ink-3 md:hidden">Amount</span>
                    <span className="font-mono text-[13.5px] tabular-nums" data-testid="po-amount">
                      {amount ? formatMoney(amount) : <span className="text-ink-4">—</span>}
                    </span>
                  </span>
                  <span className="col-span-2 flex justify-end md:col-span-1">
                    <Button type="button" variant="ghost" size="icon" aria-label={`Remove ${name}`} disabled={disabled} onClick={() => onRemove(i)} data-testid="po-remove" tabIndex={-1}>
                      <Icon name="trash" />
                    </Button>
                  </span>
                </div>
                {(qtyError || rateError || itemError) && (
                  <p role="alert" className="mt-1 text-[12.5px] text-critical" data-testid="po-line-error">
                    {[itemError, qtyError, rateError].filter(Boolean).join(" ")}
                  </p>
                )}
              </div>
            );
          })}
        </div>
      </div>
      <p className="hidden text-right text-[12.5px] text-ink-3 sm:block">{keyText("Enter next field · Shift+Enter back · ↑ ↓ line · Ctrl+Delete remove line")}</p>
    </div>
  );
}
