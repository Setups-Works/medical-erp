"use client";

import { useRef } from "react";
import { Controller, useWatch, type FieldArrayWithId, type UseFormReturn } from "react-hook-form";
import { d, fixed } from "@marunthagam/billing-engine";
import { useKeyText, Badge, Button, DatePicker, Field, Icon, Input, formatMoney, moveInGrid } from "@marunthagam/ui";
import type { SupplierClaimForm, SupplierClaimValues } from "@marunthagam/validation";

type Form = UseFormReturn<SupplierClaimForm, unknown, SupplierClaimValues>;
type FormField = FieldArrayWithId<SupplierClaimForm, "lines", "id">;

/** Keyboard order of the cells of a line: batch, expiry, quantity, rate, note. */
const COLS = 5;

const todayIso = () => {
  const n = new Date();
  return `${n.getFullYear()}-${String(n.getMonth() + 1).padStart(2, "0")}-${String(n.getDate()).padStart(2, "0")}`;
};

/** quantity × rate as exact decimals (decimal.js through billing-engine); "" until both are numbers. */
export function lineAmount(qty: string | undefined, rate: string | undefined): string {
  const q = (qty ?? "").trim();
  const r = (rate ?? "").trim();
  if (!/^\d+(\.\d+)?$/.test(q) || !/^\d+(\.\d+)?$/.test(r)) return "";
  return fixed(d(q).times(r), 4);
}

/**
 * The batches of a supplier claim, built for the keyboard like the DocumentGrid pattern: Enter next field (the date box
 * opens its calendar on Enter, so Tab leaves it), on the last field of the last line it asks for another medicine;
 * Shift+Enter back; arrow up / down same field on the next line; Ctrl+Delete removes the line (movement is `moveInGrid`).
 * Each line is one block (batch, expiry, quantity, rate, note) that stacks to two columns on a 375 px phone. The line
 * amount is shown as quantity × rate; the API computes it again.
 */
export function ClaimLinesGrid({ form, fields, onRemove, onNeedAnother, disabled, batchMax, lineNotesMax }: { form: Form; fields: FormField[]; onRemove: (index: number) => void; onNeedAnother: () => void; disabled?: boolean; batchMax: number; lineNotesMax: number }) {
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
    <div className="flex flex-col gap-2" data-testid="clm-lines">
      <div ref={body} onKeyDown={onKeyDown} role="list" aria-label="Batches on the claim" className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
        {fields.length === 0 && (
          <p className="px-4 py-8 text-center text-[13.5px] text-ink-3" data-testid="clm-lines-empty">
            No batches yet. Search a medicine above and press Enter.
          </p>
        )}
        {fields.map((f, i) => {
          const line = lines?.[i];
          const name = line?.itemName || f.itemName;
          const err = errors?.[i];
          const expired = Boolean(line?.expiryDate) && (line?.expiryDate as string) < today;
          const amount = lineAmount(line?.qty, line?.rate);
          return (
            <div key={f.id} role="listitem" className="flex flex-col gap-3 px-3 py-3 focus-within:bg-hover" data-testid="clm-line">
              <div className="flex items-start justify-between gap-2">
                <p className="min-w-0 text-[13.5px] font-medium text-ink" data-testid="clm-line-name">
                  <span className="mr-2 font-mono text-[12px] font-normal text-ink-3">{i + 1}.</span>
                  {name}
                  {expired && (
                    <span className="ml-2 inline-block align-middle">
                      <Badge tint="red">Expired</Badge>
                    </span>
                  )}
                </p>
                <span className="flex items-center gap-2">
                  {amount && (
                    <span className="font-mono text-[13px] tabular-nums text-ink" data-testid="clm-line-amount">
                      {formatMoney(amount)}
                    </span>
                  )}
                  <Button type="button" variant="ghost" size="icon" aria-label={`Remove ${name}`} disabled={disabled} onClick={() => onRemove(i)} data-testid="clm-remove" tabIndex={-1}>
                    <Icon name="trash" />
                  </Button>
                </span>
              </div>
              <div className="grid grid-cols-2 items-start gap-x-3 gap-y-3 sm:grid-cols-4">
                <Field label="Batch no." error={err?.batchNo?.message} required>
                  <Input {...form.register(`lines.${i}.batchNo`)} data-cell={`${i}:0`} data-testid="clm-batch" aria-label={`Batch number of ${name}`} autoComplete="off" maxLength={batchMax + 10} disabled={disabled} className="font-mono" />
                </Field>
                <div data-cell={`${i}:1`} data-kind="date" className="min-w-0">
                  <Field label="Expiry date" error={err?.expiryDate?.message} required>
                    <Controller control={form.control} name={`lines.${i}.expiryDate`} render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} placeholder="Pick" disabled={disabled} />} />
                  </Field>
                </div>
                <Field label="Quantity" error={err?.qty?.message} required>
                  <Input {...form.register(`lines.${i}.qty`)} data-cell={`${i}:2`} data-testid="clm-qty" aria-label={`Quantity of ${name}`} inputMode="decimal" autoComplete="off" maxLength={9} disabled={disabled} className="text-right font-mono tabular-nums" />
                </Field>
                <Field label="Rate (₹)" error={err?.rate?.message} hint="Per unit, as you want it credited." required>
                  <Input {...form.register(`lines.${i}.rate`)} data-cell={`${i}:3`} data-testid="clm-rate" aria-label={`Rate of ${name}`} inputMode="decimal" autoComplete="off" maxLength={11} disabled={disabled} className="text-right font-mono tabular-nums" />
                </Field>
                <Field label="Note" error={err?.notes?.message} optional className="col-span-2 sm:col-span-4">
                  <Input {...form.register(`lines.${i}.notes`)} data-cell={`${i}:4`} data-testid="clm-line-note" aria-label={`Note for ${name}`} autoComplete="off" maxLength={lineNotesMax + 50} disabled={disabled} />
                </Field>
              </div>
            </div>
          );
        })}
      </div>
      <p className="hidden text-right text-[12.5px] text-ink-3 sm:block">{keyText("Enter next field · Shift+Enter back · ↑ ↓ line · Ctrl+Delete remove line · date: Enter opens the calendar, Tab moves on")}</p>
    </div>
  );
}
