"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { Button, Callout, Field, Input, Select } from "@marunthagam/ui";
import { unitConversionCreate, type UnitConversionCreate, type UnitConversionCreateForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateUnitConversion, useUnitChoices } from "../queries";

const API_FIELDS = {
  CATALOG_UNIT_CONVERSION_FACTOR: "factor",
  CATALOG_UNIT_CONVERSION_FRACTION: "factor",
  CATALOG_UNIT_CONVERSION_EXISTS: "fromUnitId",
  CATALOG_UNIT_CONVERSION_LOOP: "toUnitId",
  CATALOG_UNIT_CONVERSION_SAME_UNIT: "toUnitId",
  CATALOG_UNIT_INACTIVE: "fromUnitId",
} as const;

/** Add a conversion: the larger unit, the smaller unit and how many of the smaller one the larger holds. Esc closes. */
export function UnitConversionForm({ onDone }: { onDone: () => void }) {
  const units = useUnitChoices(true);
  const create = useCreateUnitConversion();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<UnitConversionCreateForm, unknown, UnitConversionCreate>({ resolver: zodResolver(unitConversionCreate), defaultValues: { fromUnitId: "", toUnitId: "", factor: "" } });
  const { errors, isSubmitting } = form.formState;
  const options = (units.data?.items ?? []).map((u) => ({ value: u.id ?? "", label: `${u.name} (${u.code})` }));
  const from = options.find((o) => o.value === form.watch("fromUnitId"))?.label.replace(/ \(.*\)$/, "");
  const to = options.find((o) => o.value === form.watch("toUnitId"))?.label.replace(/ \(.*\)$/, "");

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) onDone();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onDone]);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await create.mutateAsync(v);
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });

  if (units.isError) return <Callout tone="critical">Couldn&rsquo;t load the units.</Callout>;

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="conversion-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Larger unit" error={errors.fromUnitId?.message} hint="For example Box." required>
        <Controller control={form.control} name="fromUnitId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={options} placeholder="Choose a unit" aria-label="Larger unit" />} />
      </Field>
      <Field label="Smaller unit" error={errors.toUnitId?.message} hint="For example Strip." required>
        <Controller control={form.control} name="toUnitId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={options} placeholder="Choose a unit" aria-label="Smaller unit" />} />
      </Field>
      <Field label={from && to ? `How many ${to} in 1 ${from}` : "How many of the smaller unit in 1 of the larger"} error={errors.factor?.message} hint="A number above 1, with up to 3 decimals." required>
        <Input inputMode="decimal" autoComplete="off" className="font-mono" data-testid="conversion-factor" {...form.register("factor")} />
      </Field>
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting} data-testid="conversion-save">
          Save
        </Button>
      </div>
    </form>
  );
}
