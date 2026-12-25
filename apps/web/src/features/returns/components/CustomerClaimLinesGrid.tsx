"use client";

import { Controller, useWatch, type FieldArrayWithId, type UseFormReturn } from "react-hook-form";
import { DatePicker, Input, formatMoney } from "@marunthagam/ui";
import type { CustomerClaimForm, CustomerClaimValues } from "@marunthagam/validation";
import { LinesTable, type LineColumn } from "@/components/LinesTable";
import { lineAmount } from "./ClaimLinesGrid";

type Form = UseFormReturn<CustomerClaimForm, unknown, CustomerClaimValues>;
type FormField = FieldArrayWithId<CustomerClaimForm, "lines", "id">;
type Props = { form: Form; fields: FormField[]; onRemove: (index: number) => void; onNeedAnother: () => void; disabled?: boolean; batchMax: number; lineNotesMax: number; showExpiry?: boolean };

/**
 * The lines of a customer claim in the dense grid every sales document uses (keys: `LinesTable`). The batch is optional. An
 * expiry return adds the batch's expiry date to each line (a date picker, not a typed cell). The amount is shown as
 * quantity × rate; the API computes it again.
 */
export function CustomerClaimLinesGrid({ form, fields, onRemove, onNeedAnother, disabled, batchMax, lineNotesMax, showExpiry }: Props) {
  const lines = useWatch({ control: form.control, name: "lines" });
  const errors = form.formState.errors.lines;
  const problem = (message?: string) => message && <p role="alert" className="mt-1 font-sans text-[12px] text-critical">{message}</p>;
  const columns: (LineColumn<FormField> | false | undefined)[] = [
    { key: "item", header: "Item", cell: (f) => <span data-testid="ccl-line-name">{f.itemName}</span> },
    {
      key: "batch",
      header: "Batch no.",
      cell: (f, i) => (
        <>
          <Input {...form.register(`lines.${i}.batchNo`)} data-testid="ccl-batch" aria-label={`Batch number of ${f.itemName}`} aria-invalid={errors?.[i]?.batchNo ? true : undefined} autoComplete="off" maxLength={batchMax + 10} disabled={disabled} className="h-8 w-32 px-2 font-mono text-[13px]" />
          {problem(errors?.[i]?.batchNo?.message)}
        </>
      ),
    },
    showExpiry && {
      key: "expiry",
      header: "Expiry date",
      cell: (_, i) => (
        <>
          <Controller control={form.control} name={`lines.${i}.expiryDate`} render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} placeholder="Pick a date" disabled={disabled} aria-label="Expiry date" />} />
          {problem(errors?.[i]?.expiryDate?.message)}
        </>
      ),
    },
    {
      key: "qty",
      header: "Quantity",
      numeric: true,
      cell: (f, i) => (
        <>
          <Input {...form.register(`lines.${i}.qty`)} data-testid="ccl-qty" aria-label={`Quantity of ${f.itemName}`} aria-invalid={errors?.[i]?.qty ? true : undefined} inputMode="decimal" autoComplete="off" maxLength={9} disabled={disabled} className="w-24" />
          {problem(errors?.[i]?.qty?.message)}
        </>
      ),
    },
    {
      key: "rate",
      header: "Rate (₹)",
      numeric: true,
      cell: (f, i) => (
        <>
          <Input {...form.register(`lines.${i}.rate`)} data-testid="ccl-rate" aria-label={`Rate of ${f.itemName}`} aria-invalid={errors?.[i]?.rate ? true : undefined} inputMode="decimal" autoComplete="off" maxLength={11} disabled={disabled} className="w-28" />
          {problem(errors?.[i]?.rate?.message)}
        </>
      ),
    },
    {
      key: "note",
      header: "Note",
      cell: (f, i) => (
        <>
          <Input {...form.register(`lines.${i}.notes`)} data-testid="ccl-line-note" aria-label={`Note for ${f.itemName}`} aria-invalid={errors?.[i]?.notes ? true : undefined} autoComplete="off" maxLength={lineNotesMax + 50} disabled={disabled} className="h-8 min-w-32 px-2 text-[13px]" />
          {problem(errors?.[i]?.notes?.message)}
        </>
      ),
    },
    {
      key: "amount",
      header: "Amount",
      numeric: true,
      cell: (_, i) => {
        const amount = lineAmount(lines?.[i]?.qty, lines?.[i]?.rate);
        return amount ? <span className="font-medium" data-testid="ccl-line-amount">{formatMoney(amount)}</span> : "—";
      },
    },
  ];

  return (
    <LinesTable
      label="Medicines on the claim"
      data-testid="ccl-lines"
      rowTestId="ccl-line"
      rows={fields}
      getKey={(f) => f.id}
      columns={columns.filter((c) => !!c)}
      onRemove={disabled ? undefined : onRemove}
      removeLabel={(f) => `Remove ${f.itemName}`}
      removeTestId="ccl-remove"
      onDone={onNeedAnother}
    />
  );
}
