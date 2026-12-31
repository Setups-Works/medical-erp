"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { DisclosureCredit, SecurityOptions } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, DatePicker, Field, Input, Select, isoDateInZone } from "@marunthagam/ui";
import { disclosureCredit, type DisclosureCreditForm as Values, type DisclosureCreditValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateDisclosureCredit, useUpdateDisclosureCredit } from "../disclosureQueries";

/** Record a reporter, or change or publish an entry. Publishing needs the day the issue was fixed and the reporter's agreement. */
export function DisclosureCreditForm({ credit, options, onDone }: { credit?: DisclosureCredit; options: SecurityOptions | undefined; onDone: () => void }) {
  const create = useCreateDisclosureCredit();
  const update = useUpdateDisclosureCredit();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<Values, unknown, DisclosureCreditValues>({
    resolver: zodResolver(disclosureCredit),
    defaultValues: {
      reporterName: credit?.reporterName ?? "",
      reporterLink: credit?.reporterLink ?? "",
      title: credit?.title ?? "",
      severity: credit?.severity ?? "",
      reportedOn: credit?.reportedOn ?? isoDateInZone("Asia/Kolkata"),
      fixedOn: credit?.fixedOn ?? "",
      published: credit?.published ?? false,
    },
  });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      if (credit?.id) await update.mutateAsync({ id: credit.id, version: credit.version ?? 0, values: v });
      else await create.mutateAsync(v);
      onDone();
    } catch (e) {
      setFormError(
        applyApiError(e, form.setError, {
          SECURITY_SEVERITY_UNKNOWN: "severity",
          SECURITY_DATE_FUTURE: "reportedOn",
          DISCLOSURE_FIXED_BEFORE_REPORTED: "fixedOn",
          DISCLOSURE_FIX_REQUIRED: "fixedOn",
          DISCLOSURE_LINK_INVALID: "reporterLink",
        }),
      );
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-4 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="credit-form">
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Reporter's name" hint="As they want to be thanked." error={errors.reporterName?.message} required>
          <Input autoComplete="off" data-testid="credit-name" {...form.register("reporterName")} />
        </Field>
        <Field label="Link" hint="Their site or profile. Only with their agreement." error={errors.reporterLink?.message} optional>
          <Input autoComplete="off" inputMode="url" placeholder="https://" data-testid="credit-link" {...form.register("reporterLink")} />
        </Field>
      </div>
      <Field label="What was found" hint="Plain words, no details an attacker could use." error={errors.title?.message} required>
        <Input autoComplete="off" data-testid="credit-title" {...form.register("title")} />
      </Field>
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Severity" error={errors.severity?.message} required>
          <Controller control={form.control} name="severity" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} placeholder="Choose" options={(options?.severities ?? []).map((c) => ({ value: c.code ?? "", label: c.label ?? "" }))} data-testid="credit-severity" />} />
        </Field>
        <Field label="Reported on" error={errors.reportedOn?.message} required>
          <Controller control={form.control} name="reportedOn" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={isoDateInZone("Asia/Kolkata")} placeholder="Pick a date" />} />
        </Field>
        <Field label="Fixed on" error={errors.fixedOn?.message} optional>
          <Controller control={form.control} name="fixedOn" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={isoDateInZone("Asia/Kolkata")} placeholder="Pick a date" />} />
        </Field>
      </div>
      <label className="flex items-center gap-2 text-[13.5px] text-ink">
        <Checkbox data-testid="credit-published" {...form.register("published")} />
        Show on the public page (the reporter agreed to be named)
      </label>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex gap-2">
        <Button type="submit" disabled={isSubmitting} data-testid="credit-save">{credit ? "Save" : "Record reporter"}</Button>
        <Button type="button" variant="ghost" onClick={onDone}>Cancel</Button>
      </div>
    </form>
  );
}
