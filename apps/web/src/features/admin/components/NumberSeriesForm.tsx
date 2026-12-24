"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { Controller, useForm, useWatch } from "react-hook-form";
import { isApiError, type NumberSeries, type NumberSeriesOptions } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Icon, Input, Select } from "@marunthagam/ui";
import { SERIES_MAX_LENGTH, SERIES_MAX_PADDING, numberSeriesForm, type NumberSeriesForm as NumberSeriesFormInput, type NumberSeriesValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateSeries, useUpdateSeries } from "../queries";
import { LOCKED_HINT, emptyNumberSeriesForm, formToNewSeriesRequest, formToSeriesUpdateRequest, lengthText, seriesLength, seriesPreview, seriesToForm } from "../utils";

const API_FIELDS = {
  TENANCY_NUMBER_SERIES_PREFIX_TAKEN: "prefix",
  TENANCY_NUMBER_SERIES_TOO_LONG: "prefix",
  TENANCY_NUMBER_SERIES_VALUE_TOO_LARGE: "nextValue",
  TENANCY_NUMBER_SERIES_NEXT_LOWER: "nextValue",
} as const;

/**
 * Add or edit one number series. Branch, document type and financial year are chosen when it is added and fixed after
 * (shown, not editable). Once a number has been issued the prefix and digits are locked. A live line shows the next
 * number as it will print, with how many of the allowed characters it uses. Whether a series or prefix already
 * exists is the API's answer. Esc closes the form.
 */
export function NumberSeriesForm({ series, options, onDone }: { series?: NumberSeries; options: NumberSeriesOptions; onDone: () => void }) {
  const create = useCreateSeries();
  const update = useUpdateSeries();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<NumberSeriesFormInput, unknown, NumberSeriesValues>({ resolver: zodResolver(numberSeriesForm), defaultValues: series ? seriesToForm(series) : emptyNumberSeriesForm });
  const { errors, isSubmitting } = form.formState;
  const locked = series?.locked === true;
  const max = options.maxLength ?? SERIES_MAX_LENGTH;

  const [prefix, padding, nextValue, fyId] = useWatch({ control: form.control, name: ["prefix", "padding", "nextValue", "fyId"] });
  const fyLabel = series?.fyLabel ?? options.financialYears?.find((f) => f.id === fyId)?.label;
  const preview = seriesPreview({ prefix: prefix ?? "", fyLabel, padding, nextValue });
  const used = seriesLength(prefix ?? "", padding);
  const over = used > max;

  // Esc closes the form from anywhere, unless an open list is using it.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented && !document.querySelector("[role=listbox]")) onDone();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onDone]);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      if (series) await update.mutateAsync({ id: series.id ?? "", body: formToSeriesUpdateRequest(v), version: series.version ?? 0 });
      else await create.mutateAsync(formToNewSeriesRequest(v));
      onDone();
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setFormError("Someone else changed this series. The list has been refreshed; close this form and try again.");
        return;
      }
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });

  const branches = (options.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }));
  const types = (options.documentTypes ?? []).map((t) => ({ value: t.code ?? "", label: t.label ?? "" }));
  const years = (options.financialYears ?? []).map((f) => ({ value: f.id ?? "", label: f.label ?? "" }));

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="number-series-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="grid gap-3 md:grid-cols-3">
        <Field label="Branch" error={errors.branchId?.message} required>
          <Controller control={form.control} name="branchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={branches} placeholder="Choose a branch" disabled={Boolean(series)} />} />
        </Field>
        <Field label="Document type" error={errors.docType?.message} required>
          <Controller control={form.control} name="docType" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={types} placeholder="Choose a document type" disabled={Boolean(series)} />} />
        </Field>
        <Field label="Financial year" error={errors.fyId?.message} required>
          <Controller control={form.control} name="fyId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={years} placeholder="Choose a year" disabled={Boolean(series)} />} />
        </Field>
      </div>
      <div className="grid gap-3 md:grid-cols-3">
        <Field label="Prefix" error={errors.prefix?.message} hint={`Letters, digits, - or /. The full number can be at most ${max} characters.`} required>
          <Input autoComplete="off" autoFocus={!series} maxLength={10} disabled={locked} className="font-mono uppercase" {...form.register("prefix")} />
        </Field>
        <Field label="Digits" error={errors.padding?.message} hint={`1 to ${SERIES_MAX_PADDING}, zeros are added in front.`} required>
          <Input type="number" inputMode="numeric" min={1} max={SERIES_MAX_PADDING} disabled={locked} className="font-mono" {...form.register("padding", { valueAsNumber: true })} />
        </Field>
        <Field label={series ? "Next number" : "Start number"} error={errors.nextValue?.message} hint={series ? "It can be raised, never lowered." : "The first number this series issues."} required>
          <Input type="number" inputMode="numeric" min={1} className="font-mono" {...form.register("nextValue", { valueAsNumber: true })} />
        </Field>
      </div>
      {locked && (
        <p className="flex items-center gap-2 text-[12.5px] text-ink-3" data-testid="series-locked-hint">
          <Icon name="lock" className="text-ink-4" />
          {LOCKED_HINT}
        </p>
      )}
      <div className="flex flex-wrap items-center gap-x-4 gap-y-1 rounded-card bg-sunken px-3 py-2" aria-live="polite">
        <span className="text-[12.5px] text-ink-3">Next number</span>
        <span className="font-mono text-[15px] font-medium text-ink" data-testid="series-preview">
          {preview ?? "—"}
        </span>
        <span className={over ? "ml-auto flex items-center gap-1 text-[12.5px] font-medium text-critical" : "ml-auto text-[12.5px] text-ink-3"} data-testid="series-length">
          {over && <Icon name="alert" />}
          {lengthText(used, max)}
          {over && " (too long)"}
        </span>
      </div>
      {series && (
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
