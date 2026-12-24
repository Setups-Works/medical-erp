"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import type { StorageCondition } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input } from "@marunthagam/ui";
import { storageConditionForm, type StorageConditionForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateStorageCondition, useUpdateStorageCondition } from "../queries";
import { emptyStorageForm, formToStorageRequest, storageToForm } from "../utils";

/** Add or edit one storage condition, in the side drawer. */
export function StorageForm({ condition, onDone }: { condition?: StorageCondition; onDone: () => void }) {
  const create = useCreateStorageCondition();
  const update = useUpdateStorageCondition();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<StorageConditionForm>({ resolver: zodResolver(storageConditionForm), defaultValues: condition ? storageToForm(condition) : emptyStorageForm });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      if (condition) await update.mutateAsync({ id: condition.id ?? "", body: formToStorageRequest(v), version: condition.version ?? 0 });
      else await create.mutateAsync(formToStorageRequest(v));
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { CATALOG_STORAGE_NAME_TAKEN: "name", CATALOG_STORAGE_RANGE_INVALID: "minTempC" }));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="storage-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="grid grid-cols-2 gap-3">
        <Field label="Name" error={errors.name?.message} className="col-span-2">
          <Input autoComplete="off" autoFocus {...form.register("name")} />
        </Field>
        <Field label="Lowest °C" error={errors.minTempC?.message} optional>
          <Input inputMode="decimal" autoComplete="off" className="font-mono" {...form.register("minTempC")} />
        </Field>
        <Field label="Highest °C" error={errors.maxTempC?.message} optional>
          <Input inputMode="decimal" autoComplete="off" className="font-mono" {...form.register("maxTempC")} />
        </Field>
      </div>
      <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
        <Checkbox className="mt-0.5" {...form.register("coldChain")} />
        <span>Cold chain (flag these medicines when stock is received)</span>
      </label>
      {condition && (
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
