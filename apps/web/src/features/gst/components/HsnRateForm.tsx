"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import type { TaxRate } from "@marunthagam/api-client";
import { useCallback, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { Button, Callout, DatePicker, Field, Input, Select } from "@marunthagam/ui";
import { hsnRateForm, type HsnRateForm as HsnRateFormInput, type HsnRateValues } from "@marunthagam/validation";
import { useCreateHsnRate } from "../queries";
import { applyGstError } from "../errors";
import { emptyHsnRateForm, formToNewHsnRateRequest, rateLabel } from "../utils";
import { useEscapeClose } from "../useEscapeClose";
import { HsnFetch } from "./HsnFetch";
import { OptionalDate } from "./OptionalDate";

const FIELDS = ["hsn", "taxRateId", "validFrom", "validTo"] as const;

/**
 * Add one HSN to rate mapping. The HSN is 4, 6 or 8 digits, the rate is picked from the business's own tax rates
 * (named by rate, cess and start date). One HSN has one rate on any day and the rate must cover the start date: both
 * are the API's answers, shown under the field or on top. Esc closes the form.
 */
export function HsnRateForm({ rates, onDone }: { rates: TaxRate[]; onDone: () => void }) {
  const create = useCreateHsnRate();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<HsnRateFormInput, unknown, HsnRateValues>({ resolver: zodResolver(hsnRateForm), defaultValues: emptyHsnRateForm });
  const { errors, isSubmitting } = form.formState;
  const close = useCallback(onDone, [onDone]);
  useEscapeClose(close);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await create.mutateAsync(formToNewHsnRateRequest(v));
      onDone();
    } catch (e) {
      setFormError(applyGstError(e, form.setError, FIELDS));
    }
  });

  const pick = (taxRateId: string, validFrom: string) => {
    form.setValue("taxRateId", taxRateId, { shouldValidate: true });
    form.setValue("validFrom", validFrom, { shouldValidate: true });
  };

  const options = rates.map((r) => ({ value: r.id ?? "", label: rateLabel(r) }));

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="hsn-rate-form" aria-label="Add HSN rate">
      {formError && <Callout tone="critical">{formError}</Callout>}
      {/* One column: the sheet is narrow, and the Tax rate field has Get GST inside it. */}
      <div className="grid gap-3">
        <Field label="HSN code" error={errors.hsn?.message} hint="4, 6 or 8 digits." required>
          <Input autoComplete="off" autoFocus inputMode="numeric" maxLength={8} className="font-mono" {...form.register("hsn")} />
        </Field>
        <Field label="Tax rate" error={errors.taxRateId?.message} required>
          <HsnFetch hsn={form.watch("hsn") ?? ""} onPick={pick}>
            <Controller control={form.control} name="taxRateId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={(v) => v && field.onChange(v)} options={options} placeholder="Choose a tax rate" />} />
          </HsnFetch>
        </Field>
        <Field label="Valid from" error={errors.validFrom?.message} required>
          <Controller control={form.control} name="validFrom" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} />} />
        </Field>
        <Field label="Valid to" error={errors.validTo?.message} hint="Leave empty until further notice.">
          <Controller control={form.control} name="validTo" render={({ field }) => <OptionalDate value={field.value} onChange={field.onChange} clearLabel="Clear the valid to date" />} />
        </Field>
      </div>
      <div className="flex items-center justify-end gap-1">
        <Button type="button" variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting}>
          Save HSN rate
        </Button>
      </div>
    </form>
  );
}
