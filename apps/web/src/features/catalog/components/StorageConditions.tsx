"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { type StorageCondition } from "@meno/api-client";
import { Badge, Button, Callout, Card, Checkbox, EmptyState, Field, Input, Skeleton } from "@meno/ui";
import { storageConditionForm, type StorageConditionForm } from "@meno/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateStorageCondition, useUpdateStorageCondition } from "../queries";
import { emptyStorageForm, formToStorageRequest, storageToForm, temperatureText } from "../utils";

type Editing = { mode: "add" } | { mode: "edit"; condition: StorageCondition } | null;

/**
 * Storage conditions (CAT-06): a name, an optional temperature range in °C and a cold-chain flag, for example
 * "2–8 °C, cold chain". Never deleted: made inactive from the edit form. What the cold-chain flag does at goods
 * receipt comes with the purchase module.
 */
export function StorageConditions({ rows, loading, showInactive }: { rows: StorageCondition[] | undefined; loading: boolean; showInactive: boolean }) {
  const [editing, setEditing] = useState<Editing>(null);
  const visible = (rows ?? []).filter((r) => showInactive || r.active);

  return (
    <Card className="flex flex-col gap-3" data-testid="storage-conditions">
      <div className="flex items-center justify-between gap-2">
        <h2 className="text-[13.5px] font-medium text-ink">Storage conditions</h2>
        <Button variant="outline" size="sm" onClick={() => setEditing({ mode: "add" })} data-testid="add-storage">
          Add storage condition
        </Button>
      </div>
      {editing?.mode === "add" && <StorageForm onDone={() => setEditing(null)} />}
      {loading ? (
        <Skeleton className="h-24" />
      ) : visible.length === 0 ? (
        <EmptyState title="No storage conditions yet." />
      ) : (
        <ul className="flex flex-col divide-y divide-line">
          {visible.map((c) => (
            <li key={c.id} className="py-2">
              {editing?.mode === "edit" && editing.condition.id === c.id ? (
                <StorageForm condition={c} onDone={() => setEditing(null)} />
              ) : (
                <div className="flex min-h-8 flex-wrap items-center gap-x-3 gap-y-1">
                  <span className={c.active ? "text-[13.5px] text-ink" : "text-[13.5px] text-ink-3"}>{c.name}</span>
                  {temperatureText(c.minTempC, c.maxTempC) && <span className="text-[12.5px] tabular-nums text-ink-3">{temperatureText(c.minTempC, c.maxTempC)}</span>}
                  {c.coldChain && <Badge tint="blue">Cold chain</Badge>}
                  {!c.active && <Badge tint="slate">Inactive</Badge>}
                  <Button variant="ghost" size="sm" className="ml-auto" onClick={() => setEditing({ mode: "edit", condition: c })} aria-label={`Edit ${c.name}`}>
                    Edit
                  </Button>
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}

function StorageForm({ condition, onDone }: { condition?: StorageCondition; onDone: () => void }) {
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
    <form
      onSubmit={onSubmit}
      noValidate
      className="flex flex-col gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]"
      onKeyDown={(e) => {
        if (e.key === "Escape") {
          e.stopPropagation();
          onDone();
        }
      }}
    >
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Name" error={errors.name?.message} className="sm:col-span-3">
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
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting}>
          Save
        </Button>
      </div>
    </form>
  );
}
