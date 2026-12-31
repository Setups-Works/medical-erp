"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { PrivilegedAction } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Select, Textarea } from "@marunthagam/ui";
import { elevationRequest, type ElevationRequestForm as FormValues, type ElevationRequestValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useRequestElevation } from "../privilegedQueries";

/** Ask for just-in-time elevation for one gated action. Someone else approves it and it ends by itself. */
export function ElevationRequestForm({ actions, defaultMinutes, maxMinutes, onDone, onCancel }: { actions: PrivilegedAction[]; defaultMinutes: number; maxMinutes: number; onDone: () => void; onCancel: () => void }) {
  const request = useRequestElevation();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<FormValues, unknown, ElevationRequestValues>({
    resolver: zodResolver(elevationRequest),
    defaultValues: { actionCode: "", minutes: String(defaultMinutes), reason: "" },
  });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await request.mutateAsync(v);
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { PRIVILEGED_ACTION_NOT_FOUND: "actionCode", PRIVILEGED_MINUTES_INVALID: "minutes", PRIVILEGED_REASON_INVALID: "reason" }));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-4 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="elevation-form">
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Action" error={errors.actionCode?.message} required>
          <Controller control={form.control} name="actionCode" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} placeholder="Choose" options={actions.map((a) => ({ value: a.code ?? "", label: a.label ?? "" }))} data-testid="elevation-action" />} />
        </Field>
        <Field label="Minutes" hint={`Up to ${maxMinutes}.`} error={errors.minutes?.message} optional>
          <Input inputMode="numeric" data-testid="elevation-minutes" {...form.register("minutes")} />
        </Field>
      </div>
      <Field label="Why you need it" error={errors.reason?.message} required>
        <Textarea rows={2} data-testid="elevation-reason" {...form.register("reason")} />
      </Field>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex gap-2">
        <Button type="submit" disabled={isSubmitting} data-testid="elevation-save">
          Ask for elevation
        </Button>
        <Button type="button" variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </form>
  );
}
