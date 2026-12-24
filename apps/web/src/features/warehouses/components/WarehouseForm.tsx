"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { Warehouse } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input, Select } from "@marunthagam/ui";
import { warehouseForm, type WarehouseForm as WarehouseFormValues } from "@marunthagam/validation";
import { useBranches } from "@/features/branches/queries";
import { applyApiError } from "@/lib/problem";
import { useCreateWarehouse, useUpdateWarehouse } from "../queries";
import { emptyWarehouseForm, formToWarehouseRequest, warehouseToForm } from "../utils";

/** Add or edit one warehouse, in the side drawer. The branch is chosen when adding and is fixed afterwards. */
export function WarehouseForm({ warehouse, onDone }: { warehouse?: Warehouse; onDone: () => void }) {
  const create = useCreateWarehouse();
  const update = useUpdateWarehouse();
  const branches = useBranches(undefined, 0);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<WarehouseFormValues>({ resolver: zodResolver(warehouseForm), defaultValues: warehouse ? warehouseToForm(warehouse) : emptyWarehouseForm });
  const { errors, isSubmitting } = form.formState;
  const branchOptions = (branches.data?.items ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }));

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      if (warehouse) await update.mutateAsync({ id: warehouse.id ?? "", body: formToWarehouseRequest(v), version: warehouse.version ?? 0 });
      else await create.mutateAsync(formToWarehouseRequest(v));
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { TENANCY_WAREHOUSE_NAME_TAKEN: "name", TENANCY_WAREHOUSE_CODE_TAKEN: "code", TENANCY_BRANCH_NOT_FOUND: "branchId" }));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="warehouse-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Branch" error={errors.branchId?.message}>
        <Controller control={form.control} name="branchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={branchOptions} placeholder="Choose a branch" disabled={Boolean(warehouse)} />} />
      </Field>
      <div className="grid grid-cols-2 gap-3">
        <Field label="Code" error={errors.code?.message}>
          <Input autoComplete="off" className="font-mono uppercase" {...form.register("code")} />
        </Field>
        <Field label="Name" error={errors.name?.message}>
          <Input autoComplete="off" autoFocus {...form.register("name")} />
        </Field>
      </div>
      <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
        <Checkbox className="mt-0.5" {...form.register("coldRoom")} />
        <span>Cold room (kept at a cold-chain temperature)</span>
      </label>
      {warehouse && (
        <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
          <Checkbox className="mt-0.5" {...form.register("active")} />
          <span>Active</span>
        </label>
      )}
      <div className="flex items-center justify-end gap-2">
        <Button variant="ghost" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" loading={isSubmitting}>
          Save
        </Button>
      </div>
    </form>
  );
}
