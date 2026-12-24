"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useCallback, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { Button, Callout, DatePicker, Field } from "@marunthagam/ui";
import { endDateForm, type EndDateForm as EndDateFormInput } from "@marunthagam/validation";
import { applyGstError } from "../errors";
import { PERIOD_MESSAGE, SAVED_RATE_HINT, endBeforeStart } from "../utils";
import { useEscapeClose } from "../useEscapeClose";

/**
 * Give a saved tax rate or HSN rate its end date, the only change either allows. `summary` names the row being ended
 * ("7.50% + 0.00% cess, from 01 Apr 2026"); `save` makes the call with the row's version. The end date can't be before
 * the row's own start (checked here for speed, the API checks again). Esc closes the form.
 */
export function EndDateForm({ summary, validFrom, current, save, onDone, testId }: { summary: string; validFrom: string | undefined; current: string | undefined; save: (validTo: string) => Promise<unknown>; onDone: () => void; testId: string }) {
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<EndDateFormInput>({ resolver: zodResolver(endDateForm), defaultValues: { validTo: current ?? "" } });
  const { errors, isSubmitting } = form.formState;
  const close = useCallback(onDone, [onDone]);
  useEscapeClose(close);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    if (endBeforeStart(validFrom, v.validTo)) {
      form.setError("validTo", { type: "validate", message: PERIOD_MESSAGE });
      return;
    }
    try {
      await save(v.validTo);
      onDone();
    } catch (e) {
      setFormError(applyGstError(e, form.setError, ["validTo"]));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid={testId} aria-label={`End date for ${summary}`}>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <p className="text-[13.5px] font-medium text-ink">End date for {summary}</p>
      <div className="grid gap-3 sm:max-w-[320px]">
        <Field label="Valid to" error={errors.validTo?.message} hint={SAVED_RATE_HINT} required>
          <Controller control={form.control} name="validTo" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} min={validFrom} />} />
        </Field>
      </div>
      <div className="flex items-center justify-end gap-1">
        <Button type="button" variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting}>
          Save end date
        </Button>
      </div>
    </form>
  );
}
