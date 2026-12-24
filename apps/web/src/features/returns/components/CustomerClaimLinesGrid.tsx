"use client";

import { useRef } from "react";
import { Controller, useWatch, type FieldArrayWithId, type UseFormReturn } from "react-hook-form";
import { useKeyText, Button, DatePicker, Field, Icon, Input, formatMoney, moveInGrid } from "@marunthagam/ui";
import type { CustomerClaimForm, CustomerClaimValues } from "@marunthagam/validation";
import { lineAmount } from "./ClaimLinesGrid";

type Form = UseFormReturn<CustomerClaimForm, unknown, CustomerClaimValues>;
type FormField = FieldArrayWithId<CustomerClaimForm, "lines", "id">;

/** Keyboard order of the typed cells of a line: batch, quantity, rate, note (the expiry date is a picker between batch and quantity). */
const COLS = 4;

/**
 * The lines of a customer claim, built for the keyboard like the supplier claim grid: Enter next field, on the last
 * field of the last line it asks for another medicine; Shift+Enter back; arrow up / down same field on the next line;
 * Ctrl+Delete removes the line (movement is `moveInGrid`). The batch is optional. Each line is one block that stacks to
 * two columns on a 375 px phone. An expiry return adds the batch's expiry date to each line (a date picker, not a typed cell). The line amount is shown as quantity × rate; the API computes it again.
 */
export function CustomerClaimLinesGrid({ form, fields, onRemove, onNeedAnother, disabled, batchMax, lineNotesMax, showExpiry }: { form: Form; fields: FormField[]; onRemove: (index: number) => void; onNeedAnother: () => void; disabled?: boolean; batchMax: number; lineNotesMax: number; showExpiry?: boolean }) {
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
    const cell = (e.target as HTMLElement).closest<HTMLElement>("[data-cell]");
    const key = cell?.getAttribute("data-cell");
    if (e.defaultPrevented || disabled || !cell || !key || !body.current?.contains(e.target as Node)) return;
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
    <div className="flex flex-col gap-2" data-testid="ccl-lines">
      <div ref={body} onKeyDown={onKeyDown} role="list" aria-label="Medicines on the claim" className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
        {fields.length === 0 && (
          <p className="px-4 py-8 text-center text-[13.5px] text-ink-3" data-testid="ccl-lines-empty">
            No medicines yet. Search a medicine above and press Enter.
          </p>
        )}
        {fields.map((f, i) => {
          const line = lines?.[i];
          const name = line?.itemName || f.itemName;
          const err = errors?.[i];
          const amount = lineAmount(line?.qty, line?.rate);
          return (
            <div key={f.id} role="listitem" className="flex flex-col gap-3 px-3 py-3 focus-within:bg-hover" data-testid="ccl-line">
              <div className="flex items-start justify-between gap-2">
                <p className="min-w-0 text-[13.5px] font-medium text-ink" data-testid="ccl-line-name">
                  <span className="mr-2 font-mono text-[12px] font-normal text-ink-3">{i + 1}.</span>
                  {name}
                </p>
                <span className="flex items-center gap-2">
                  {amount && (
                    <span className="font-mono text-[13px] tabular-nums text-ink" data-testid="ccl-line-amount">
                      {formatMoney(amount)}
                    </span>
                  )}
                  <Button type="button" variant="ghost" size="icon" aria-label={`Remove ${name}`} disabled={disabled} onClick={() => onRemove(i)} data-testid="ccl-remove" tabIndex={-1}>
                    <Icon name="trash" />
                  </Button>
                </span>
              </div>
              <div className={showExpiry ? "grid grid-cols-2 items-start gap-x-3 gap-y-3 sm:grid-cols-5" : "grid grid-cols-2 items-start gap-x-3 gap-y-3 sm:grid-cols-4"}>
                <Field label="Batch no." error={err?.batchNo?.message} optional>
                  <Input {...form.register(`lines.${i}.batchNo`)} data-cell={`${i}:0`} data-testid="ccl-batch" aria-label={`Batch number of ${name}`} autoComplete="off" maxLength={batchMax + 10} disabled={disabled} className="font-mono" />
                </Field>
                {showExpiry && (
                  <Field label="Expiry date" error={err?.expiryDate?.message} required>
                    <Controller control={form.control} name={`lines.${i}.expiryDate`} render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} placeholder="Pick a date" disabled={disabled} />} />
                  </Field>
                )}
                <Field label="Quantity" error={err?.qty?.message} required>
                  <Input {...form.register(`lines.${i}.qty`)} data-cell={`${i}:1`} data-testid="ccl-qty" aria-label={`Quantity of ${name}`} inputMode="decimal" autoComplete="off" maxLength={9} disabled={disabled} className="text-right font-mono tabular-nums" />
                </Field>
                <Field label="Rate (₹)" error={err?.rate?.message} hint="Credit per unit; for a rate difference, the difference." required>
                  <Input {...form.register(`lines.${i}.rate`)} data-cell={`${i}:2`} data-testid="ccl-rate" aria-label={`Rate of ${name}`} inputMode="decimal" autoComplete="off" maxLength={11} disabled={disabled} className="text-right font-mono tabular-nums" />
                </Field>
                <Field label="Note" error={err?.notes?.message} optional>
                  <Input {...form.register(`lines.${i}.notes`)} data-cell={`${i}:3`} data-testid="ccl-line-note" aria-label={`Note for ${name}`} autoComplete="off" maxLength={lineNotesMax + 50} disabled={disabled} />
                </Field>
              </div>
            </div>
          );
        })}
      </div>
      <p className="hidden text-right text-[12.5px] text-ink-3 sm:block">{keyText("Enter next field · Shift+Enter back · ↑ ↓ line · Ctrl+Delete remove line")}</p>
    </div>
  );
}
