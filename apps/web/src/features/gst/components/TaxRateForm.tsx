"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useCallback, useState } from "react";
import { Controller, useForm, useWatch } from "react-hook-form";
import { Button, Callout, DatePicker, Field, Input } from "@marunthagam/ui";
import { taxRateForm, type TaxRateForm as TaxRateFormInput, type TaxRateValues } from "@marunthagam/validation";
import { useCreateTaxRate } from "../queries";
import { applyGstError } from "../errors";
import { SAVED_RATE_HINT, emptyTaxRateForm, formToNewTaxRateRequest } from "../utils";
import { useEscapeClose } from "../useEscapeClose";
import { OptionalDate } from "./OptionalDate";
import { TaxRatePresets } from "./TaxRatePresets";

const FIELDS = ["rate", "cess", "validFrom", "validTo"] as const;

/**
 * Add one tax rate: the rate, an optional cess, when it starts and optionally when it ends. A saved rate is never
 * edited (the hint says so), it is ended and a new one added. Whether the same rate already applies in that period
 * is the API's answer. Esc closes the form.
 */
export function TaxRateForm({ onDone }: { onDone: () => void }) {
  const create = useCreateTaxRate();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<TaxRateFormInput, unknown, TaxRateValues>({ resolver: zodResolver(taxRateForm), defaultValues: emptyTaxRateForm });
  const { errors, isSubmitting } = form.formState;
  const close = useCallback(onDone, [onDone]);
  useEscapeClose(close);
  const typedRate = useWatch({ control: form.control, name: "rate" });

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await create.mutateAsync(formToNewTaxRateRequest(v));
      onDone();
    } catch (e) {
      setFormError(applyGstError(e, form.setError, FIELDS));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="tax-rate-form" aria-label="Add tax rate">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <TaxRatePresets
        selected={typedRate}
        onPick={(p) => {
          form.reset({ rate: p.rate, cess: Number(p.cess) === 0 ? "" : p.cess, validFrom: p.validFrom, validTo: "" });
          setFormError(null);
        }}
      />
      <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-4">
        <Field label="Rate (%)" error={errors.rate?.message} hint="0 to 100, up to 2 decimals." required>
          <Input autoComplete="off" autoFocus inputMode="decimal" maxLength={6} className="font-mono" {...form.register("rate")} />
        </Field>
        <Field label="Cess (%)" error={errors.cess?.message} hint="Leave empty if there is none.">
          <Input autoComplete="off" inputMode="decimal" maxLength={6} className="font-mono" {...form.register("cess")} />
        </Field>
        <Field label="Valid from" error={errors.validFrom?.message} required>
          <Controller control={form.control} name="validFrom" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} />} />
        </Field>
        <Field label="Valid to" error={errors.validTo?.message} hint="Leave empty until further notice.">
          <Controller control={form.control} name="validTo" render={({ field }) => <OptionalDate value={field.value} onChange={field.onChange} clearLabel="Clear the valid to date" />} />
        </Field>
      </div>
      <p className="text-[12.5px] text-ink-3">{SAVED_RATE_HINT}</p>
      <div className="flex items-center justify-end gap-1">
        <Button type="button" variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting}>
          Save rate
        </Button>
      </div>
    </form>
  );
}
