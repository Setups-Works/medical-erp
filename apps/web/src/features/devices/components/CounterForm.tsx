"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type Counter, type DeviceOptions, type PrinterProfile } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input, Select } from "@marunthagam/ui";
import { counterForm, DEVICE_NAME_MAX, NO_PRINTER_PROFILE, type CounterFormValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { POS_COLUMN_OPTIONS } from "@/features/pos/columns";
import { useChangeCounter, useCreateCounter } from "../queries";
import { COUNTER_CODE_FIELDS, STALE_MESSAGE } from "../utils";

/** Add or edit one counter (inside a drawer). The default printer profile can only be one of the counter's own branch. */
export function CounterForm({ counter, options, profiles, onDone, onReload }: { counter?: Counter; options: DeviceOptions; profiles: PrinterProfile[]; onDone: () => void; onReload: () => void }) {
  const create = useCreateCounter();
  const change = useChangeCounter();
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const branches = options.branches ?? [];
  const form = useForm<CounterFormValues>({
    resolver: zodResolver(counterForm),
    defaultValues: {
      branchId: counter?.branchId ?? (branches.length === 1 ? (branches[0]?.id ?? "") : ""),
      name: counter?.name ?? "",
      printerProfileId: counter?.printerProfileId ?? NO_PRINTER_PROFILE,
      hasCashDrawer: counter?.hasCashDrawer ?? false,
      visibleLineColumns: counter?.visibleLineColumns ?? POS_COLUMN_OPTIONS.map(({ value }) => value),
      active: counter?.active ?? true,
    },
  });
  const { errors, isSubmitting } = form.formState;
  const branchId = form.watch("branchId");
  const visibleLineColumns = form.watch("visibleLineColumns");
  // Active profiles of the chosen branch; the counter's current one stays visible even if it was made inactive since.
  const choices = [
    { value: NO_PRINTER_PROFILE, label: "No printer profile" },
    ...profiles
      .filter((p) => p.branchId === branchId && (p.active || p.id === counter?.printerProfileId))
      .map((p) => ({ value: p.id ?? "", label: p.active ? (p.name ?? "") : `${p.name} (inactive)` })),
  ];

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    setStale(false);
    const printerProfileId = v.printerProfileId === NO_PRINTER_PROFILE ? undefined : v.printerProfileId;
    try {
      if (counter) await change.mutateAsync({ id: counter.id ?? "", version: counter.version ?? 0, body: { name: v.name, printerProfileId, hasCashDrawer: v.hasCashDrawer, active: v.active, visibleLineColumns: v.visibleLineColumns } });
      else await create.mutateAsync({ branchId: v.branchId, name: v.name, printerProfileId, hasCashDrawer: v.hasCashDrawer, visibleLineColumns: v.visibleLineColumns });
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") return setStale(true);
      setFormError(applyApiError(e, form.setError, COUNTER_CODE_FIELDS));
      return;
    }
    onDone();
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="counter-form">
      {stale && (
        <Callout tone="warning" action={<Button variant="outline" size="sm" onClick={onReload}>Reload</Button>}>
          {STALE_MESSAGE}
        </Callout>
      )}
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Branch" error={errors.branchId?.message} hint={counter ? "A counter stays with its branch." : undefined} required>
        <Controller
          control={form.control}
          name="branchId"
          render={({ field }) => (
            <Select
              ref={field.ref}
              value={field.value}
              onValueChange={(v) => {
                field.onChange(v);
                form.setValue("printerProfileId", NO_PRINTER_PROFILE); // a profile belongs to one branch
              }}
              disabled={Boolean(counter)}
              placeholder="Choose a branch"
              options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))}
            />
          )}
        />
      </Field>
      <Field label="Counter name" error={errors.name?.message} hint="For example Counter 1." required>
        <Input autoComplete="off" autoFocus maxLength={DEVICE_NAME_MAX} {...form.register("name")} />
      </Field>
      <Field label="Default printer profile" error={errors.printerProfileId?.message} hint="Bills at this counter print with it." optional>
        <Controller control={form.control} name="printerProfileId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={choices} />} />
      </Field>
      <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
        <Checkbox className="mt-0.5" {...form.register("hasCashDrawer")} />
        <span>
          This counter has a cash drawer
          <span className="block text-[12.5px] text-ink-3">Opening it from Marunthagam needs the desktop app, which isn't built yet.</span>
        </span>
      </label>
      <fieldset className="flex flex-col gap-2 rounded-tile border border-line p-3" data-testid="counter-pos-columns">
        <legend className="px-1 text-[13px] font-medium text-ink">POS line columns</legend>
        <p className="text-[12px] text-ink-3">Choose optional fields for this counter. They are hidden automatically on narrow screens.</p>
        <div className="grid gap-1 sm:grid-cols-2">
          {POS_COLUMN_OPTIONS.map(({ value, label }) => (
            <label key={value} className="flex min-h-9 cursor-pointer items-center gap-2 text-[13px] text-ink">
              <Checkbox
                checked={visibleLineColumns.includes(value)}
                onChange={(event) => {
                  const selected = new Set(form.getValues("visibleLineColumns"));
                  if (event.target.checked) selected.add(value);
                  else selected.delete(value);
                  form.setValue("visibleLineColumns", [...selected], { shouldDirty: true, shouldValidate: true });
                }}
                data-testid={`counter-column-${value}`}
              />
              {label}
            </label>
          ))}
        </div>
        {errors.visibleLineColumns?.message && <p className="text-[12px] text-critical" role="alert">{errors.visibleLineColumns.message}</p>}
      </fieldset>
      {counter && (
        <div className="flex flex-col gap-1">
          <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
            <Checkbox className="mt-0.5" {...form.register("active")} />
            <span>Active</span>
          </label>
          {errors.active?.message && (
            <p className="text-[12.5px] text-critical" role="alert">
              {errors.active.message}
            </p>
          )}
        </div>
      )}
      <div className="flex items-center justify-end gap-2">
        <Button type="button" variant="ghost" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" loading={isSubmitting} data-testid="counter-save">
          {counter ? "Save changes" : "Add counter"}
        </Button>
      </div>
    </form>
  );
}
