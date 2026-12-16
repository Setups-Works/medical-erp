"use client";

import { Controller, type UseFormReturn } from "react-hook-form";
import { Field, FieldGroup, Input, Select } from "@meno/ui";
import type { ItemAddForm } from "@meno/validation";
import { useSuppliers } from "@/features/party/queries";
import { usePermissions } from "@/hooks/usePermissions";

const NONE = "none";
const RANKS = [
  ["supplier1", "First choice supplier"],
  ["supplier2", "Second choice"],
  ["supplier3", "Third choice"],
] as const;

/** Lead time and ranked suppliers of a new medicine (CAT-27). The supplier lists need permission to see suppliers. */
export function ItemStockDefaults({ form }: { form: UseFormReturn<ItemAddForm> }) {
  const permissions = usePermissions();
  const canSee = permissions.has("party.supplier.view");
  const suppliers = useSuppliers({ active: true }, 0);
  const options = [{ value: NONE, label: "Not set" }, ...(canSee ? (suppliers.data?.items ?? []) : []).map((s) => ({ value: s.id ?? "", label: s.name ?? "" }))];

  return (
    <FieldGroup title="Buying defaults" description="Who you usually buy it from and how long it takes to arrive." className="mt-6">
      <div className="grid gap-4 md:grid-cols-2">
        <Field label="Lead time (days)" error={form.formState.errors.leadTimeDays?.message} optional>
          <Input inputMode="numeric" className="font-mono" data-testid="add-leadTimeDays" {...form.register("leadTimeDays")} />
        </Field>
        {canSee &&
          RANKS.map(([name, label]) => (
            <Field key={name} label={label} error={form.formState.errors[name]?.message} optional>
              <Controller control={form.control} name={name} render={({ field }) => <Select ref={field.ref} value={field.value || NONE} onValueChange={(v) => field.onChange(v === NONE ? "" : v)} options={options} />} />
            </Field>
          ))}
      </div>
    </FieldGroup>
  );
}
