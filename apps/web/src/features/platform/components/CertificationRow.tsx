"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { SecurityCertificationView } from "@marunthagam/api-client";
import { Badge, Button, Callout, DatePicker, Field, Input, Select, formatDate, isoDateInZone } from "@marunthagam/ui";
import { certificationEdit, type CertificationEdit, type CertificationEditForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useUpdateCertification } from "../securityQueries";
import { CERT_STATUS, toOptions } from "./SecurityPart";

/** ISO 27001 readiness, the VAPT round (with the next one due) and ASVS L2: status, dates and a note. */
export function CertificationRow({ cert: c, canManage }: { cert: SecurityCertificationView; canManage: boolean }) {
  const update = useUpdateCertification();
  const [editing, setEditing] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<CertificationEditForm, unknown, CertificationEdit>({
    resolver: zodResolver(certificationEdit),
    defaultValues: { status: c.status ?? "NOT_STARTED", targetOn: c.targetOn ?? "", lastOn: c.lastOn ?? "", note: c.note ?? "" },
  });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await update.mutateAsync({ code: c.code ?? "", version: c.version ?? 0, body: v });
      setEditing(false);
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { SECURITY_DATE_FUTURE: "lastOn", SECURITY_STATUS_INVALID: "status" }));
    }
  });
  return (
    <div className="flex flex-col gap-3 px-4 py-3">
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className="min-w-0 flex-1 basis-64">
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
            <span>{c.label}</span>
            <Badge tint={c.status === "CERTIFIED" ? "green" : c.status === "NOT_STARTED" ? "slate" : "blue"}>{CERT_STATUS[c.status ?? "NOT_STARTED"]}</Badge>
            {c.overdue && <Badge tint="red">Next round overdue</Badge>}
          </p>
          {c.note && <p className="mt-0.5 text-[12.5px] text-ink-3">{c.note}</p>}
          <p className="mt-0.5 text-[12px] text-ink-3">
            {c.lastOn ? `Last ${formatDate(c.lastOn)}` : "Not done yet"}
            {c.nextDueOn ? ` · next due ${formatDate(c.nextDueOn)}` : ""}
            {c.targetOn ? ` · target ${formatDate(c.targetOn)}` : ""}
          </p>
        </div>
        {canManage && !editing && (
          <Button variant="outline" size="sm" onClick={() => setEditing(true)} data-testid={`cert-edit-${c.code}`}>
            Change
          </Button>
        )}
      </div>
      {editing && (
        <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 sm:max-w-2xl" data-testid="cert-form">
          <div className="grid gap-3 sm:grid-cols-3">
            <Field label="Status" error={errors.status?.message} required>
              <Controller control={form.control} name="status" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={toOptions(CERT_STATUS)} />} />
            </Field>
            <Field label="Last done" error={errors.lastOn?.message} optional>
              <Controller control={form.control} name="lastOn" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={isoDateInZone("Asia/Kolkata")} placeholder="Pick a date" />} />
            </Field>
            <Field label="Target" error={errors.targetOn?.message} optional>
              <Controller control={form.control} name="targetOn" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} placeholder="Pick a date" />} />
            </Field>
          </div>
          <Field label="Note" error={errors.note?.message} optional>
            <Input autoComplete="off" {...form.register("note")} />
          </Field>
          {formError && <Callout tone="critical">{formError}</Callout>}
          <div className="flex gap-2">
            <Button type="submit" size="sm" disabled={isSubmitting} data-testid="cert-save">
              Save
            </Button>
            <Button type="button" variant="ghost" size="sm" onClick={() => setEditing(false)}>
              Cancel
            </Button>
          </div>
        </form>
      )}
    </div>
  );
}
