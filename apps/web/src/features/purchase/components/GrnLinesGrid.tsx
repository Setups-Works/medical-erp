"use client";

import { useRef } from "react";
import { Controller, useWatch, type FieldArrayWithId, type UseFormReturn } from "react-hook-form";
import { useKeyText, Badge, Button, DatePicker, Field, Icon, Input, moveInGrid } from "@marunthagam/ui";
import type { GoodsReceiptForm, GoodsReceiptValues } from "@marunthagam/validation";
import { isExpiredOn, todayIso } from "../grnUtils";

type Form = UseFormReturn<GoodsReceiptForm, unknown, GoodsReceiptValues>;
type FormField = FieldArrayWithId<GoodsReceiptForm, "lines", "id">;
type QtyKey = "receivedQty" | "freeQty" | "shortQty" | "excessQty" | "damagedQty";

/** Keyboard order of the cells of a line: batch, mfg, expiry, MRP, received, free, short, excess, damaged, note. */
const COLS = 10;
const QTY_FIELDS: { key: QtyKey; label: string; testId: string; cell: number; required?: boolean }[] = [
  { key: "receivedQty", label: "Received", testId: "grn-received", cell: 4 },
  { key: "freeQty", label: "Free", testId: "grn-free", cell: 5 },
  { key: "shortQty", label: "Short", testId: "grn-short", cell: 6 },
  { key: "excessQty", label: "Excess", testId: "grn-excess", cell: 7 },
  { key: "damagedQty", label: "Damaged", testId: "grn-damaged", cell: 8 },
];

/**
 * The medicine lines of a goods received note, built for the keyboard like the DocumentGrid pattern: Enter next field
 * (the two date boxes open their calendar on Enter, so Tab leaves them), on the last field of the last line it asks for
 * another medicine; Shift+Enter back; arrow up / down same field on the next line; Ctrl+Delete removes the line
 * (movement is `moveInGrid`). Each line is a two-row block (batch, dates, MRP, then the five quantities and a note) so
 * it fits a 1280 px counter PC without sideways scrolling and stacks to two columns on a 375 px phone. Quantities stay
 * as typed text; an empty box means 0.
 */
export function GrnLinesGrid({ form, fields, onRemove, onNeedAnother, disabled, batchMax, lineNotesMax }: { form: Form; fields: FormField[]; onRemove: (index: number) => void; onNeedAnother: () => void; disabled?: boolean; batchMax: number; lineNotesMax: number }) {
  const keyText = useKeyText();
  const body = useRef<HTMLDivElement>(null);
  const lines = useWatch({ control: form.control, name: "lines" });
  const errors = form.formState.errors.lines;
  const today = todayIso();

  const cellOf = (row: number, col: number) => body.current?.querySelector<HTMLElement>(`[data-cell="${row}:${col}"]`) ?? null;
  const focusCell = (row: number, col: number) => {
    const el = cellOf(row, col);
    const target = el?.matches("input") ? (el as HTMLInputElement) : el?.querySelector<HTMLElement>("button");
    target?.focus();
    if (target instanceof HTMLInputElement) target.select();
  };

  const onKeyDown = (e: React.KeyboardEvent<HTMLDivElement>) => {
    const cell = (e.target as HTMLElement).closest<HTMLElement>("[data-cell]");
    const key = cell?.getAttribute("data-cell");
    if (e.defaultPrevented || disabled || !cell || !key || !body.current?.contains(e.target as Node)) return;
    // Enter on a date box opens the calendar (the box's own job); Shift+Enter and the other keys move.
    if (cell.getAttribute("data-kind") === "date" && e.key === "Enter" && !e.shiftKey) return;
    const [row, col] = key.split(":").map(Number) as [number, number];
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
    <div className="flex flex-col gap-2" data-testid="grn-lines">
      <div ref={body} onKeyDown={onKeyDown} role="list" aria-label="Medicines on the goods received note" className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
        {fields.length === 0 && (
          <p className="px-4 py-8 text-center text-[13.5px] text-ink-3" data-testid="grn-lines-empty">
            No medicines yet. Search one above and press Enter.
          </p>
        )}
        {fields.map((f, i) => {
          const line = lines?.[i];
          const name = line?.itemName || f.itemName;
          const err = errors?.[i];
          const expired = isExpiredOn(line?.expiryDate, today);
          return (
            <div key={f.id} role="listitem" className="flex flex-col gap-3 px-3 py-3 focus-within:bg-hover" data-testid="grn-line">
              <div className="flex items-start justify-between gap-2">
                <p className="min-w-0 text-[13.5px] font-medium text-ink" data-testid="grn-line-name">
                  <span className="mr-2 font-mono text-[12px] font-normal text-ink-3">{i + 1}.</span>
                  {name}
                  {expired && (
                    <span className="ml-2 inline-block align-middle" data-testid="grn-expired">
                      <Badge tint="red">Expired</Badge>
                    </span>
                  )}
                </p>
                <Button type="button" variant="ghost" size="icon" aria-label={`Remove ${name}`} disabled={disabled} onClick={() => onRemove(i)} data-testid="grn-remove" tabIndex={-1}>
                  <Icon name="trash" />
                </Button>
              </div>
              {expired && <p className="-mt-1 text-[12.5px] text-ink-3">This batch is already past its expiry date. It can be recorded, and it stays flagged as expired.</p>}
              <div className="grid grid-cols-2 items-start gap-x-3 gap-y-3 sm:grid-cols-5">
                <Field label="Batch no." error={err?.batchNo?.message} required>
                  <Input {...form.register(`lines.${i}.batchNo`)} data-cell={`${i}:0`} data-testid="grn-batch" aria-label={`Batch number of ${name}`} autoComplete="off" maxLength={batchMax + 10} disabled={disabled} className="font-mono" />
                </Field>
                <div data-cell={`${i}:1`} data-kind="date" className="min-w-0">
                  <Field label="Mfg date" error={err?.mfgDate?.message} optional>
                    <Controller control={form.control} name={`lines.${i}.mfgDate`} render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={today} placeholder="Pick" disabled={disabled} />} />
                  </Field>
                </div>
                <div data-cell={`${i}:2`} data-kind="date" className="min-w-0">
                  <Field label="Expiry date" error={err?.expiryDate?.message} required>
                    <Controller control={form.control} name={`lines.${i}.expiryDate`} render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={line?.mfgDate || undefined} placeholder="Pick" disabled={disabled} />} />
                  </Field>
                </div>
                <Field label="MRP (₹)" error={err?.mrp?.message} required>
                  <Input {...form.register(`lines.${i}.mrp`)} data-cell={`${i}:3`} data-testid="grn-mrp" aria-label={`MRP of ${name}`} inputMode="decimal" autoComplete="off" maxLength={11} disabled={disabled} className="text-right font-mono tabular-nums" />
                </Field>
                {QTY_FIELDS.map((q) => (
                  <Field key={q.key} label={q.label} error={err?.[q.key]?.message}>
                    <Input {...form.register(`lines.${i}.${q.key}`)} data-cell={`${i}:${q.cell}`} data-testid={q.testId} aria-label={`${q.label} quantity of ${name}`} inputMode="decimal" autoComplete="off" maxLength={9} disabled={disabled} className="text-right font-mono tabular-nums" />
                  </Field>
                ))}
                <Field label="Note" error={err?.notes?.message} optional className="col-span-2 sm:col-span-5">
                  <Input {...form.register(`lines.${i}.notes`)} data-cell={`${i}:9`} data-testid="grn-line-note" aria-label={`Note for ${name}`} autoComplete="off" maxLength={lineNotesMax + 50} disabled={disabled} />
                </Field>
              </div>
            </div>
          );
        })}
      </div>
      <p className="hidden text-right text-[12.5px] text-ink-3 sm:block">{keyText("Enter next field · Shift+Enter back · ↑ ↓ line · Ctrl+Delete remove line · dates: Enter opens the calendar, Tab moves on")}</p>
    </div>
  );
}
