"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { StatusNotice } from "@marunthagam/api-client";
import { Button, Callout, Field, Select, Textarea } from "@marunthagam/ui";
import { INCIDENT_STATES, MAINTENANCE_STATES, statusUpdate, type StatusUpdateValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { PHASE } from "@/features/status/labels";
import { usePostStatusUpdate } from "../statusQueries";

/** Post what changed: move an incident along (resolved closes it) or cancel a maintenance window. */
export function StatusUpdateForm({ notice, onDone }: { notice: StatusNotice; onDone: () => void }) {
  const post = usePostStatusUpdate();
  const [formError, setFormError] = useState<string | null>(null);
  const states = notice.kind === "INCIDENT" ? INCIDENT_STATES : MAINTENANCE_STATES;
  const form = useForm<StatusUpdateValues>({ resolver: zodResolver(statusUpdate), defaultValues: { state: notice.state ?? "", message: "" } });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await post.mutateAsync({ id: notice.id ?? "", version: notice.version ?? 0, values: v });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { STATUS_STATE_INVALID: "state" }));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="mt-2 flex flex-col gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="update-form">
      <Field label="State" error={errors.state?.message} required>
        <Controller control={form.control} name="state" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={states.map((s) => ({ value: s, label: PHASE[s] ?? s }))} data-testid="update-state" />} />
      </Field>
      <Field label="What changed" error={errors.message?.message} required>
        <Textarea rows={2} data-testid="update-message" {...form.register("message")} />
      </Field>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex gap-2">
        <Button type="submit" size="sm" disabled={isSubmitting} data-testid="update-save">Post update</Button>
        <Button type="button" variant="ghost" size="sm" onClick={onDone}>Cancel</Button>
      </div>
    </form>
  );
}
