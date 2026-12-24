"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { SecurityOptions } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, Input, Select, Textarea, isoDateInZone } from "@marunthagam/ui";
import { findingCreate, type FindingCreate, type FindingCreateForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateFinding } from "../securityQueries";

/** Record a finding from a VAPT round or a scan. Its deadline comes from the severity (set in the API, shown on the row). */
export function FindingForm({ options, onDone, onCancel }: { options: SecurityOptions | undefined; onDone: () => void; onCancel: () => void }) {
  const create = useCreateFinding();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<FindingCreateForm, unknown, FindingCreate>({
    resolver: zodResolver(findingCreate),
    defaultValues: { source: "", severity: "", title: "", detail: "", reference: "", foundOn: isoDateInZone("Asia/Kolkata") },
  });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await create.mutateAsync(v);
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { SECURITY_SOURCE_UNKNOWN: "source", SECURITY_SEVERITY_UNKNOWN: "severity", SECURITY_DATE_FUTURE: "foundOn" }));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-4 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="finding-form">
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Where it came from" error={errors.source?.message} required>
          <Controller control={form.control} name="source" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} placeholder="Choose" options={(options?.sources ?? []).map((c) => ({ value: c.code ?? "", label: c.label ?? "" }))} data-testid="finding-source" />} />
        </Field>
        <Field label="Severity" hint="Sets the patch deadline." error={errors.severity?.message} required>
          <Controller control={form.control} name="severity" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} placeholder="Choose" options={(options?.severities ?? []).map((c) => ({ value: c.code ?? "", label: `${c.label} (${c.patchDays} days)` }))} data-testid="finding-severity" />} />
        </Field>
        <Field label="Found on" error={errors.foundOn?.message} required>
          <Controller control={form.control} name="foundOn" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={isoDateInZone("Asia/Kolkata")} placeholder="Pick a date" />} />
        </Field>
      </div>
      <Field label="Title" error={errors.title?.message} required>
        <Input autoComplete="off" data-testid="finding-title" {...form.register("title")} />
      </Field>
      <Field label="Details" error={errors.detail?.message} optional>
        <Textarea rows={2} {...form.register("detail")} />
      </Field>
      <Field label="Ticket or report reference" error={errors.reference?.message} optional>
        <Input autoComplete="off" {...form.register("reference")} />
      </Field>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex gap-2">
        <Button type="submit" disabled={isSubmitting} data-testid="finding-save">
          Record finding
        </Button>
        <Button type="button" variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </form>
  );
}
