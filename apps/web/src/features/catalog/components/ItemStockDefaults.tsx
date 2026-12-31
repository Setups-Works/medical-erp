"use client";

import { Controller, type UseFormReturn } from "react-hook-form";
import { Field, FieldGroup, Input, Select } from "@marunthagam/ui";
import type { ItemAddForm } from "@marunthagam/validation";
import { useSuppliers } from "@/features/party/queries";
import { useWarehouses } from "@/features/warehouses/queries";
import { usePermissions } from "@/hooks/usePermissions";

const NONE = "none";
const RANKS = [
  ["supplier1", "First choice supplier"],
  ["supplier2", "Second choice"],
  ["supplier3", "Third choice"],
] as const;

/** Lead time, ranked suppliers and default in / out warehouse of a new medicine (CAT-27). Each list needs permission to see it. */
export function ItemStockDefaults({ form }: { form: UseFormReturn<ItemAddForm> }) {
  const permissions = usePermissions();
  const canSee = permissions.has("party.supplier.view");
  const suppliers = useSuppliers({ active: true }, 0);
  const canSeeWarehouses = permissions.has("tenancy.warehouse.view");
  const warehouses = useWarehouses({ active: true }, canSeeWarehouses);
  const warehouseOptions = [{ value: NONE, label: "Not set" }, ...(canSeeWarehouses ? (warehouses.data ?? []) : []).map((w) => ({ value: w.id ?? "", label: `${w.name ?? ""} (${w.branchName ?? ""})` }))];
  const options = [{ value: NONE, label: "Not set" }, ...(canSee ? (suppliers.data?.items ?? []) : []).map((s) => ({ value: s.id ?? "", label: s.name ?? "" }))];

  return (
    <FieldGroup title="Buying defaults" description="Who you usually buy it from, how long it takes to arrive and where it is kept." className="mt-6">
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
        {canSeeWarehouses &&
          (
            [
              ["defaultInWarehouseId", "Receive into warehouse"],
              ["defaultOutWarehouseId", "Issue from warehouse"],
            ] as const
          ).map(([name, label]) => (
            <Field key={name} label={label} error={form.formState.errors[name]?.message} optional>
              <Controller control={form.control} name={name} render={({ field }) => <Select ref={field.ref} value={field.value || NONE} onValueChange={(v) => field.onChange(v === NONE ? "" : v)} options={warehouseOptions} />} />
            </Field>
          ))}
      </div>
    </FieldGroup>
  );
}
