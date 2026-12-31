"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { Warehouse, WarehouseBranchSetting } from "@marunthagam/api-client";
import { Badge, Button, Callout, Field, Select } from "@marunthagam/ui";
import { NO_WAREHOUSE, warehouseSettingForm, type WarehouseSettingForm } from "@marunthagam/validation";
import { SetupFix } from "@/components/SetupFix";
import { applyApiError } from "@/lib/problem";
import { useUpdateWarehouseSetting } from "../queries";
import { formToSettingRequest, settingToForm } from "../utils";

/** One branch's default receiving and issuing warehouse. Choices are the branch's active warehouses. */
export function WarehouseSettingRow({ setting, warehouses, canChange }: { setting: WarehouseBranchSetting; warehouses: Warehouse[]; canChange: boolean }) {
  const update = useUpdateWarehouseSetting();
  const [formError, setFormError] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);
  const form = useForm<WarehouseSettingForm>({ resolver: zodResolver(warehouseSettingForm), values: settingToForm(setting) });
  const { errors, isSubmitting, isDirty } = form.formState;
  const options = [{ value: NO_WAREHOUSE, label: "None" }, ...warehouses.map((w) => ({ value: w.id ?? "", label: w.coldRoom ? `${w.name} (cold room)` : (w.name ?? "") }))];
  const name = setting.branchName ?? "branch";

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    setSaved(false);
    try {
      await update.mutateAsync({ branchId: setting.branchId ?? "", body: formToSettingRequest(v), version: setting.version ?? 0 });
      setSaved(true);
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { TENANCY_DEFAULT_WAREHOUSE_INVALID: "defaultInWarehouseId" }));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="warehouse-setting-row" aria-label={`Default warehouses of ${name}`}>
      <div className="flex flex-wrap items-center gap-2">
        <span className="text-[14px] font-medium text-ink">{name}</span>
        <span className="font-mono text-[12.5px] text-ink-3">{setting.branchCode}</span>
        <Badge tint="slate">{setting.activeWarehouses === 1 ? "1 warehouse" : `${setting.activeWarehouses ?? 0} warehouses`}</Badge>
      </div>
      {formError && <Callout tone="critical">{formError}</Callout>}
      {warehouses.length === 0 ? (
        <div className="flex flex-wrap items-center gap-3 text-[12.5px] text-ink-3">
          <p>No active warehouses in this branch yet.</p>
          <SetupFix need="warehouse" />
        </div>
      ) : (
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Receives stock into" hint="Purchases land here unless a medicine has its own default." error={errors.defaultInWarehouseId?.message}>
            <Controller control={form.control} name="defaultInWarehouseId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={options} disabled={!canChange} />} />
          </Field>
          <Field label="Issues stock from" hint="Sales take stock from here unless a medicine has its own default." error={errors.defaultOutWarehouseId?.message}>
            <Controller control={form.control} name="defaultOutWarehouseId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={options} disabled={!canChange} />} />
          </Field>
        </div>
      )}
      {canChange && warehouses.length > 0 && (
        <div className="flex items-center justify-end gap-3">
          {saved && !isDirty && <span className="text-[12.5px] text-ink-3" role="status">Saved</span>}
          <Button type="submit" size="sm" loading={isSubmitting} disabled={!isDirty}>
            Save
          </Button>
        </div>
      )}
    </form>
  );
}
