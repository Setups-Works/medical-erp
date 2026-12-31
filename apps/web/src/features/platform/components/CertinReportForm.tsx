"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { SecurityIncidentView } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, Input, isoDateInZone } from "@marunthagam/ui";
import { certinReport, type CertinReport, type CertinReportForm as Values } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useReportIncident } from "../securityQueries";

/** Record that CERT-In was told: its reference, and when (empty = now). A late report is kept and marked late. */
export function CertinReportForm({ incident, onDone }: { incident: SecurityIncidentView; onDone: () => void }) {
  const report = useReportIncident();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<Values, unknown, CertinReport>({ resolver: zodResolver(certinReport), defaultValues: { reportedOn: "", reportedTime: "", reference: "" } });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await report.mutateAsync({ id: incident.id ?? "", version: incident.version ?? 0, body: v });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { SECURITY_REPORT_BEFORE_DETECTION: "reportedOn", SECURITY_DATE_FUTURE: "reportedOn" }));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 sm:max-w-xl" data-testid="certin-form">
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="CERT-In reference" error={errors.reference?.message} required>
          <Input autoComplete="off" data-testid="certin-reference" {...form.register("reference")} />
        </Field>
        <Field label="Reported on" hint="Leave the date and time empty for now." error={errors.reportedOn?.message} optional>
          <Controller control={form.control} name="reportedOn" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={isoDateInZone("Asia/Kolkata")} placeholder="Pick a date" />} />
        </Field>
        <Field label="Time (24 hour)" hint="For example 14:30." error={errors.reportedTime?.message} optional>
          <Input inputMode="numeric" placeholder="HH:mm" autoComplete="off" {...form.register("reportedTime")} />
        </Field>
      </div>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex gap-2">
        <Button type="submit" size="sm" disabled={isSubmitting} data-testid="certin-save">
          Record report
        </Button>
        <Button type="button" variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
      </div>
    </form>
  );
}
