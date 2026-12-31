"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import type { UnitConversion } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, Field, Input } from "@marunthagam/ui";
import { unitConversionFactorEdit, type UnitConversionFactor, type UnitConversionFactorForm } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useDeleteUnitConversion, useUpdateUnitConversion } from "../queries";

/** One conversion: "1 Box = 10 Strip". The factor changes inline; "Remove" asks first. */
export function UnitConversionRow({ conversion: c }: { conversion: UnitConversion }) {
  const update = useUpdateUnitConversion();
  const remove = useDeleteUnitConversion();
  const [editing, setEditing] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<UnitConversionFactorForm, unknown, UnitConversionFactor>({ resolver: zodResolver(unitConversionFactorEdit), defaultValues: { factor: c.factor ?? "" } });
  const from = c.fromUnit?.name ?? "";
  const to = c.toUnit?.name ?? "";

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await update.mutateAsync({ id: c.id ?? "", factor: v.factor, version: c.version ?? 0 });
      setEditing(false);
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { CATALOG_UNIT_CONVERSION_FACTOR: "factor", CATALOG_UNIT_CONVERSION_FRACTION: "factor" }));
    }
  });

  return (
    <div className="flex flex-col gap-2">
      <div className="flex flex-wrap items-center gap-x-4 gap-y-1">
        <p className="min-w-0 flex-1 basis-56 text-[13.5px] text-ink">
          1 {from} = <span className="font-mono">{c.factor}</span> {to}
        </p>
        {!editing && (
          <div className="flex gap-1">
            <Button variant="ghost" size="sm" onClick={() => { form.reset({ factor: c.factor ?? "" }); setEditing(true); }} aria-label={`Change the factor for ${from} to ${to}`}>
              Change
            </Button>
            <Button variant="ghost" size="sm" onClick={() => setConfirming(true)} aria-label={`Remove the conversion ${from} to ${to}`}>
              Remove
            </Button>
          </div>
        )}
      </div>
      {editing && (
        <form onSubmit={onSubmit} noValidate className="flex flex-col gap-2 sm:max-w-sm" data-testid="factor-form">
          {formError && <Callout tone="critical">{formError}</Callout>}
          <Field label={`How many ${to} in 1 ${from}`} error={form.formState.errors.factor?.message} required>
            <Input inputMode="decimal" autoComplete="off" autoFocus className="font-mono" data-testid="factor-input" {...form.register("factor")} />
          </Field>
          <div className="flex gap-2">
            <Button type="submit" size="sm" loading={form.formState.isSubmitting} data-testid="factor-save">
              Save
            </Button>
            <Button type="button" variant="ghost" size="sm" onClick={() => setEditing(false)}>
              Cancel
            </Button>
          </div>
        </form>
      )}
      <ConfirmDialog
        open={confirming}
        onOpenChange={setConfirming}
        title={`Remove 1 ${from} = ${c.factor} ${to}?`}
        description="Use this for a conversion added by mistake. You can add it again later."
        confirmLabel="Remove"
        tone="destructive"
        pending={remove.isPending}
        onConfirm={() => remove.mutate(c.id ?? "", { onSuccess: () => setConfirming(false) })}
      />
      {remove.isError && <Callout tone="critical">{problemMessage(remove.error, "Couldn't remove it.")}</Callout>}
    </div>
  );
}
