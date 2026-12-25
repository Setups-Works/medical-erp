"use client";

import type { UseFormReturn } from "react-hook-form";
import { Button, Checkbox, Field, Input, formatMoney } from "@marunthagam/ui";
import type { SalesInvoiceCreateValues } from "@marunthagam/validation";
import { packExpiry, qtyText, type BilledBatch } from "../invoiceTotals";
import type { SalesLinesProps } from "./SalesLinesGrid";

const FIELDS = [
  ["qty", "Quantity"],
  ["discountPct", "Discount %"],
  ["cashDiscountPct", "Cash discount %"],
  ["specialDiscountPct", "Special discount %"],
] as const;

type Props = { form: UseFormReturn<SalesInvoiceCreateValues>; index: number; batch?: BilledBatch; short?: string; amount?: string; usual: SalesLinesProps["usual"]; onRemove: () => void };

/** One medicine on the invoice, on a phone. */
export function SalesLineCard({ form, index, batch, short, amount, usual, onRemove }: Props) {
  const errors = form.formState.errors.lines?.[index];
  const name = batch?.itemName ?? "";
  return (
    <li className="flex flex-col gap-3 px-4 py-3" data-testid="sales-line">
      <div className="flex items-start justify-between gap-3">
        <span className="min-w-0">
          <span className="block text-[13.5px] font-medium break-words text-ink">{name}</span>
          <span className="block text-[12.5px] text-ink-3">{`Batch ${batch?.batchNo ?? ""} · Exp ${packExpiry(batch?.expiryDate)} · MRP ${formatMoney(batch?.mrp)} · Stock ${qtyText(batch?.onHand)}`}</span>
        </span>
        <Button type="button" variant="ghost" size="sm" onClick={onRemove} aria-label={`Remove ${name}`}>Remove</Button>
      </div>
      <div className="grid grid-cols-2 gap-3">
        {FIELDS.map(([field, label]) => (
          <Field key={field} label={label} error={errors?.[field]?.message ?? (field === "qty" ? short || undefined : undefined)}>
            <Input inputMode="decimal" autoComplete="off" className="text-right font-mono" placeholder={field === "qty" ? undefined : usual[field]} data-testid={`line-${index}-${field}`} {...form.register(`lines.${index}.${field}`)} />
          </Field>
        ))}
      </div>
      <div className="flex items-center justify-between gap-3 text-[12.5px] text-ink-2">
        <label className="flex items-center gap-2"><Checkbox {...form.register(`lines.${index}.replacement`)} data-testid="line-replacement" />Replaces returned goods</label>
        {amount && <span className="font-mono font-medium tabular-nums text-ink">{formatMoney(amount)}</span>}
      </div>
    </li>
  );
}
