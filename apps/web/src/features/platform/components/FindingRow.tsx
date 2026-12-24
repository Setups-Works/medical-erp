"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { SecurityFinding, SecurityOptions } from "@marunthagam/api-client";
import { Badge, Button, Callout, Field, Input, Select, Textarea, formatDate } from "@marunthagam/ui";
import { findingEditChecked, type FindingEdit, type FindingEditForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useUpdateFinding } from "../securityQueries";
import { FINDING_STATUS, SeverityBadge, toOptions } from "./SecurityPart";

/** One finding with its deadline; staff who may manage change its severity, status and notes in place. */
export function FindingRow({ finding: f, options, canManage }: { finding: SecurityFinding; options: SecurityOptions | undefined; canManage: boolean }) {
  const update = useUpdateFinding();
  const [editing, setEditing] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const status = FINDING_STATUS[f.status ?? "OPEN"] ?? FINDING_STATUS.OPEN!;
  const form = useForm<FindingEditForm, unknown, FindingEdit>({
    resolver: zodResolver(findingEditChecked),
    defaultValues: { severity: f.severity ?? "", title: f.title ?? "", detail: f.detail ?? "", reference: f.reference ?? "", status: f.status ?? "OPEN" },
  });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await update.mutateAsync({ id: f.id ?? "", version: f.version ?? 0, body: v });
      setEditing(false);
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { SECURITY_RISK_REASON_REQUIRED: "detail", SECURITY_STATUS_INVALID: "status", SECURITY_SEVERITY_UNKNOWN: "severity" }));
    }
  });

  return (
    <div className="flex flex-col gap-3 px-4 py-3">
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className="min-w-0 flex-1 basis-64">
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
            <span className="font-medium">{f.title}</span>
            <SeverityBadge code={f.severity} />
            <Badge tint={status.tint}>{status.label}</Badge>
            {f.overdue && <Badge tint="red">Past its deadline</Badge>}
          </p>
          {f.detail && <p className="mt-0.5 text-[12.5px] text-ink-3">{f.detail}</p>}
          <p className="mt-0.5 text-[12px] text-ink-3">
            {options?.sources?.find((s) => s.code === f.source)?.label ?? f.source} · found {formatDate(f.foundOn)} · fix by {formatDate(f.dueOn)}
            {f.resolvedOn ? ` · closed ${formatDate(f.resolvedOn)}` : ""}
            {f.reference ? ` · ${f.reference}` : ""}
          </p>
        </div>
        {canManage && !editing && (
          <Button variant="outline" size="sm" onClick={() => setEditing(true)} data-testid={`finding-edit-${f.id}`}>
            Change
          </Button>
        )}
      </div>
      {editing && (
        <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="finding-edit-form">
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Severity" error={errors.severity?.message} required>
              <Controller control={form.control} name="severity" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={(options?.severities ?? []).map((c) => ({ value: c.code ?? "", label: c.label ?? "" }))} />} />
            </Field>
            <Field label="Status" error={errors.status?.message} required>
              <Controller control={form.control} name="status" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={toOptions(Object.fromEntries(Object.entries(FINDING_STATUS).map(([k, v]) => [k, v.label])))} data-testid="finding-status" />} />
            </Field>
          </div>
          <Field label="Title" error={errors.title?.message} required>
            <Input autoComplete="off" {...form.register("title")} />
          </Field>
          <Field label="Details" hint="Accepting a risk needs the reason here." error={errors.detail?.message} optional>
            <Textarea rows={2} data-testid="finding-detail" {...form.register("detail")} />
          </Field>
          <Field label="Reference" error={errors.reference?.message} optional>
            <Input autoComplete="off" {...form.register("reference")} />
          </Field>
          {formError && <Callout tone="critical">{formError}</Callout>}
          <div className="flex gap-2">
            <Button type="submit" size="sm" disabled={isSubmitting} data-testid="finding-update">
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
