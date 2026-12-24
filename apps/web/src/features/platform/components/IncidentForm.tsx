"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { SecurityOptions } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, DatePicker, Field, Input, Select, Textarea, isoDateInZone } from "@marunthagam/ui";
import { incidentCreate, type IncidentCreate, type IncidentCreateForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateIncident } from "../securityQueries";

/** Open an incident. When CERT-In must be told, the clock starts from the time it was noticed. */
export function IncidentForm({ options, certinHours, onDone, onCancel }: { options: SecurityOptions | undefined; certinHours: number | undefined; onDone: () => void; onCancel: () => void }) {
  const create = useCreateIncident();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<IncidentCreateForm, unknown, IncidentCreate>({
    resolver: zodResolver(incidentCreate),
    defaultValues: { title: "", summary: "", severity: "", detectedOn: "", detectedTime: "", certinReportable: false },
  });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await create.mutateAsync(v);
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { SECURITY_SEVERITY_UNKNOWN: "severity", SECURITY_DATE_FUTURE: "detectedOn" }));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-4 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="incident-form">
      <Field label="What happened" error={errors.title?.message} required>
        <Input autoComplete="off" data-testid="incident-title" {...form.register("title")} />
      </Field>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Severity" error={errors.severity?.message} required>
          <Controller control={form.control} name="severity" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} placeholder="Choose" options={(options?.severities ?? []).map((c) => ({ value: c.code ?? "", label: c.label ?? "" }))} data-testid="incident-severity" />} />
        </Field>
        <Field label="Noticed on" hint="Leave the date and time empty for now." error={errors.detectedOn?.message} optional>
          <Controller control={form.control} name="detectedOn" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={isoDateInZone("Asia/Kolkata")} placeholder="Pick a date" />} />
        </Field>
      </div>
      <Field label="Time noticed (24 hour)" hint="For example 14:30." error={errors.detectedTime?.message} optional>
        <Input inputMode="numeric" placeholder="HH:mm" autoComplete="off" data-testid="incident-time" {...form.register("detectedTime")} />
      </Field>
      <Field label="Summary" error={errors.summary?.message} optional>
        <Textarea rows={2} {...form.register("summary")} />
      </Field>
      <label className="flex cursor-pointer items-center gap-2 text-[13.5px] text-ink">
        <Checkbox data-testid="incident-reportable" {...form.register("certinReportable")} />
        CERT-In must be told{certinHours ? ` (within ${certinHours} hours of noticing it)` : ""}
      </label>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex gap-2">
        <Button type="submit" disabled={isSubmitting} data-testid="incident-save">
          Open incident
        </Button>
        <Button type="button" variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </form>
  );
}
