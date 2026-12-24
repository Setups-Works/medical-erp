"use client";

import type { UseFormReturn } from "react-hook-form";
import { Field, FieldGroup, Input } from "@marunthagam/ui";
import type { ItemAddForm } from "@marunthagam/validation";

const FIELDS = [
  ["purchaseDiscountPct", "Purchase discount %", "What the supplier usually gives you."],
  ["saleDiscountPct", "Usual sale discount %", "What you usually give the customer."],
  ["maxDiscountPct", "Maximum discount %", "The lower of this and the staff role's limit will apply."],
  ["minMarkupPct", "Minimum mark-up %", "Over cost."],
  ["maxMarkupPct", "Maximum mark-up %", "Over cost."],
  ["commissionPct", "Commission %", "On the sale of this product."],
] as const;

/** Price defaults of a new medicine (PRC-12, PRC-13). Stored with the medicine; bills don't apply them yet. */
export function ItemPriceDefaults({ form }: { form: UseFormReturn<ItemAddForm> }) {
  return (
    <FieldGroup title="Price defaults" description="Saved with the medicine. Billing doesn't apply them yet." className="mt-6">
      <div className="grid gap-4 md:grid-cols-3">
        {FIELDS.map(([name, label, hint]) => (
          <Field key={name} label={label} hint={hint} error={form.formState.errors[name]?.message} optional>
            <Input inputMode="decimal" className="font-mono" data-testid={`add-${name}`} {...form.register(name)} />
          </Field>
        ))}
      </div>
    </FieldGroup>
  );
}
