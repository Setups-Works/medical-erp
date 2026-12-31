"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type RateChangePreview, type TaxRate } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, Select, Textarea, formatDate } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { RATE_CHANGE_NOTES_MAX, parseHsnList, rateChangeForm, type RateChangeForm as RateChangeFormInput, type RateChangeValues } from "@marunthagam/validation";
import { applyGstError } from "../errors";
import { useApplyRateChange, usePreviewRateChange } from "../queries";
import { emptyRateChangeForm, formToRateChangeRequest, hsnCountText, rateLabel, refusedHsns } from "../utils";
import { RateChangeReport } from "./RateChangeReport";

const FIELDS = ["hsnText", "taxRateId", "effectiveFrom", "notes"] as const;

function hsnProblem(problem: Record<string, unknown>): boolean {
  const errors = Array.isArray(problem.errors) ? (problem.errors as { field?: unknown }[]) : [];
  return problem.field === "hsns" || errors.some((x) => typeof x.field === "string" && x.field.startsWith("hsns"));
}

/**
 * A new GST rate change: HSN codes (typed or pasted), the new rate (one of the business's own), the first day and
 * notes. "Preview" asks the API what each HSN would do and the impact; "Apply" saves it. Changing any field drops the
 * preview, so what is applied is always what was previewed. HSNs that can't take the change can be removed in one go.
 */
export function NewRateChangeForm({ rates, today, onDone }: { rates: TaxRate[]; today: string; onDone: () => void }) {
  const preview = usePreviewRateChange();
  const apply = useApplyRateChange();
  const [formError, setFormError] = useState<string | null>(null);
  const [shown, setShown] = useState<RateChangePreview | null>(null);
  const form = useForm<RateChangeFormInput, unknown, RateChangeValues>({ resolver: zodResolver(rateChangeForm), defaultValues: emptyRateChangeForm(today) });
  const { errors, isSubmitting } = form.formState;
  const [notes] = form.watch(["notes"]);

  const fail = (e: unknown) => {
    // The API names the list "hsns" (or "hsns[2]" for one code); the form shows it under the HSN codes box.
    if (isApiError(e) && hsnProblem(e.problem)) {
      form.setError("hsnText", { type: "server", message: problemMessage(e) });
      return;
    }
    setFormError(applyGstError(e, form.setError, FIELDS));
  };

  const onPreview = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      setShown(await preview.mutateAsync(formToRateChangeRequest(v)));
    } catch (e) {
      fail(e);
    }
  });

  const onApply = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await apply.mutateAsync(formToRateChangeRequest(v));
      onDone();
    } catch (e) {
      setShown(null);
      fail(e);
    }
  });

  const removeRefused = () => {
    const refused = new Set(refusedHsns(shown?.lines));
    form.setValue("hsnText", parseHsnList(form.getValues("hsnText")).filter((h) => !refused.has(h)).join(", "), { shouldValidate: true });
    setShown(null);
  };

  // Any edit makes the preview stale: it is dropped until "Preview" is pressed again.
  const drop = () => shown && setShown(null);
  const options = rates.map((r) => ({ value: r.id ?? "", label: rateLabel(r) }));
  const refused = refusedHsns(shown?.lines);

  return (
    <form onSubmit={onPreview} onChange={drop} noValidate className="flex flex-col gap-3" data-testid="rate-change-form" aria-label="New GST rate change">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="HSN codes" error={errors.hsnText?.message} hint="4, 6 or 8 digits each; separate with commas, spaces or new lines. Up to 200." required>
        <Textarea rows={3} autoFocus autoComplete="off" className="font-mono" {...form.register("hsnText")} data-testid="rate-change-hsns" />
      </Field>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="New tax rate" error={errors.taxRateId?.message} required>
          <Controller
            control={form.control}
            name="taxRateId"
            render={({ field }) => (
              <Select
                ref={field.ref}
                value={field.value}
                onValueChange={(v) => {
                  field.onChange(v);
                  drop();
                }}
                options={options}
                placeholder="Choose a tax rate"
              />
            )}
          />
        </Field>
        <Field label="Change date" error={errors.effectiveFrom?.message} hint="Bills dated on or after this day use the new rate." required>
          <Controller
            control={form.control}
            name="effectiveFrom"
            render={({ field }) => (
              <DatePicker
                ref={field.ref}
                value={field.value}
                min={today}
                onChange={(v) => {
                  field.onChange(v);
                  drop();
                }}
              />
            )}
          />
        </Field>
      </div>
      <Field label="Notes" error={errors.notes?.message} hint={`${notes?.length ?? 0} / ${RATE_CHANGE_NOTES_MAX}. For example, the notification number.`} optional>
        <Textarea rows={2} maxLength={RATE_CHANGE_NOTES_MAX} {...form.register("notes")} />
      </Field>

      {shown && (
        <div className="flex flex-col gap-3" data-testid="rate-change-preview">
          <p className="text-[13.5px] text-ink">
            {hsnCountText(shown.lines?.length)} to {newRateText(shown)} from {formatDate(shown.effectiveFrom)}.
          </p>
          {refused.length > 0 && (
            <Callout
              tone="warning"
              action={
                <Button type="button" variant="outline" size="sm" onClick={removeRefused} data-testid="rate-change-remove-refused">
                  Remove {refused.length === 1 ? "it" : "them"}
                </Button>
              }
            >
              {refused.length === 1 ? `HSN ${refused[0]} can't take this change.` : `${refused.length} HSN codes can't take this change: ${refused.join(", ")}.`}
            </Callout>
          )}
          <RateChangeReport lines={shown.lines ?? []} totals={shown.totals} rate={shown.rate} cess={shown.cess} testId="rate-change-preview-report" />
        </div>
      )}

      <div className="flex items-center justify-end gap-1">
        <Button type="button" variant="ghost" size="sm" onClick={onDone} disabled={isSubmitting}>
          Cancel
        </Button>
        {shown && shown.applicable ? (
          <Button type="button" size="sm" loading={isSubmitting} onClick={() => void onApply()} data-testid="rate-change-apply">
            Apply change
          </Button>
        ) : (
          <Button type="submit" size="sm" loading={isSubmitting} data-testid="rate-change-preview-button">
            Preview
          </Button>
        )}
      </div>
    </form>
  );
}

function newRateText(p: RateChangePreview): string {
  return `${p.rate}%${p.cess && p.cess !== "0.00" ? ` + ${p.cess}% cess` : ""}`;
}
