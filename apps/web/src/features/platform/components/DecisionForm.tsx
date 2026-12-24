"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Button, Callout, Field, Input } from "@marunthagam/ui";
import { elevationDecision, type ElevationDecisionForm, type ElevationDecisionValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";

/** Approve or refuse a request. Someone else's, never yours (the API refuses that too). */
export function DecisionForm({ withMinutes, defaultMinutes, onDecide, onCancel, testId }: { withMinutes: boolean; defaultMinutes?: number; onDecide: (v: ElevationDecisionValues) => Promise<unknown>; onCancel: () => void; testId: string }) {
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<ElevationDecisionForm, unknown, ElevationDecisionValues>({
    resolver: zodResolver(elevationDecision),
    defaultValues: { approve: true, minutes: defaultMinutes ? String(defaultMinutes) : "", note: "" },
  });
  const { errors, isSubmitting } = form.formState;
  const submit = (approve: boolean) =>
    form.handleSubmit(async (v) => {
      setFormError(null);
      try {
        await onDecide({ ...v, approve });
      } catch (e) {
        setFormError(applyApiError(e, form.setError, { PRIVILEGED_MINUTES_INVALID: "minutes", PRIVILEGED_NOTE_REQUIRED: "note" }));
      }
    });
  return (
    <form noValidate className="flex flex-col gap-3 sm:max-w-xl" data-testid={testId} onSubmit={(e) => e.preventDefault()}>
      <div className="grid gap-3 sm:grid-cols-2">
        {withMinutes && (
          <Field label="Minutes to grant" hint="Fewer than asked is fine." error={errors.minutes?.message} optional>
            <Input inputMode="numeric" data-testid={`${testId}-minutes`} {...form.register("minutes")} />
          </Field>
        )}
        <Field label="Note" hint="Needed when you refuse." error={errors.note?.message} optional>
          <Input autoComplete="off" data-testid={`${testId}-note`} {...form.register("note")} />
        </Field>
      </div>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex flex-wrap gap-2">
        <Button type="button" size="sm" disabled={isSubmitting} onClick={() => void submit(true)()} data-testid={`${testId}-approve`}>
          Approve
        </Button>
        <Button type="button" variant="outline" size="sm" disabled={isSubmitting} onClick={() => void submit(false)()} data-testid={`${testId}-refuse`}>
          Refuse
        </Button>
        <Button type="button" variant="ghost" size="sm" onClick={onCancel}>
          Close
        </Button>
      </div>
    </form>
  );
}
