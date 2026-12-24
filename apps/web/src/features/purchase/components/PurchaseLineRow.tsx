"use client";

import type { UseFormReturn } from "react-hook-form";
import { Button, Field, Input, formatMoney } from "@marunthagam/ui";
import type { PurchaseEntryForm } from "@marunthagam/validation";

const FIELDS = [
  ["batchNo", "Batch", "text"],
  ["expiry", "Expiry MM/YYYY", "text"],
  ["qty", "Qty (packs)", "decimal"],
  ["freeQty", "Free", "decimal"],
  ["rate", "Rate", "decimal"],
  ["mrp", "MRP", "decimal"],
  ["ptr", "PTR", "decimal"],
  ["pts", "PTS", "decimal"],
  ["sellingRate", "Selling rate", "decimal"],
  ["schemePct", "Scheme %", "decimal"],
  ["discountPct", "Discount %", "decimal"],
  ["cashDiscountPct", "Cash discount %", "decimal"],
  ["specialDiscountPct", "Special discount %", "decimal"],
] as const;

/** One medicine on the invoice. `agreed` is the supplier's agreed rate, shown when the typed rate is above it (PTY-14). */
export function PurchaseLineRow({ form, index, agreed, onRemove }: { form: UseFormReturn<PurchaseEntryForm>; index: number; agreed?: string; onRemove: () => void }) {
  const errors = form.formState.errors.lines?.[index];
  const name = form.watch(`lines.${index}.itemName`);
  const rate = form.watch(`lines.${index}.rate`);
  // Number() only compares two amounts to raise a flag; no amount is calculated from it.
  const above = agreed && rate && Number(rate) > Number(agreed);
  return (
    <li className="flex flex-col gap-3 px-4 py-3" data-testid="purchase-line">
      <div className="flex items-start justify-between gap-3">
        <span className="min-w-0 break-words text-[13.5px] font-medium text-ink">{name}</span>
        <Button type="button" variant="ghost" size="sm" onClick={onRemove} aria-label={`Remove ${name}`}>
          Remove
        </Button>
      </div>
      <div className="grid grid-cols-2 gap-3 sm:grid-cols-4 xl:grid-cols-6">
        {FIELDS.map(([field, label, mode]) => (
          <Field key={field} label={label} error={errors?.[field]?.message}>
            <Input inputMode={mode === "decimal" ? "decimal" : "text"} autoComplete="off" className="font-mono" data-testid={`line-${index}-${field}`} {...form.register(`lines.${index}.${field}`)} />
          </Field>
        ))}
      </div>
      {above && (
        <p className="text-[12.5px] text-critical" data-testid="rate-deviation">
          Above the agreed rate of {formatMoney(agreed)}.
        </p>
      )}
    </li>
  );
}
