"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { SecurityControl } from "@marunthagam/api-client";
import { Badge, Button, Callout, Field, Input, Select } from "@marunthagam/ui";
import { controlEdit, type ControlEdit, type ControlEditForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useUpdateControl } from "../securityQueries";
import { CONTROL_STATUS } from "./SecurityPart";

/** One supply-chain, edge or secure-development control with the evidence that backs its status. */
export function ControlRow({ control: c, canManage }: { control: SecurityControl; canManage: boolean }) {
  const update = useUpdateControl();
  const [editing, setEditing] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const status = CONTROL_STATUS[c.status ?? "NOT_YET"] ?? CONTROL_STATUS.NOT_YET!;
  const form = useForm<ControlEditForm, unknown, ControlEdit>({ resolver: zodResolver(controlEdit), defaultValues: { status: c.status ?? "NOT_YET", evidence: c.evidence ?? "" } });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await update.mutateAsync({ code: c.code ?? "", version: c.version ?? 0, body: v });
      setEditing(false);
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { SECURITY_STATUS_INVALID: "status" }));
    }
  });
  return (
    <div className="flex flex-col gap-3 px-4 py-3">
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className="min-w-0 flex-1 basis-64">
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
            <span>{c.label}</span>
            <Badge tint={status.tint}>{status.label}</Badge>
          </p>
          {c.evidence && <p className="mt-0.5 text-[12.5px] text-ink-3">{c.evidence}</p>}
        </div>
        {canManage && !editing && (
          <Button variant="outline" size="sm" onClick={() => setEditing(true)} data-testid={`control-edit-${c.code}`}>
            Change
          </Button>
        )}
      </div>
      {editing && (
        <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 sm:max-w-xl" data-testid="control-form">
          <Field label="Status" error={errors.status?.message} required>
            <Controller control={form.control} name="status" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={Object.entries(CONTROL_STATUS).map(([value, v]) => ({ value, label: v.label }))} data-testid="control-status" />} />
          </Field>
          <Field label="Evidence" hint="Where someone can check it: a file, a workflow, a setting." error={errors.evidence?.message} optional>
            <Input autoComplete="off" {...form.register("evidence")} />
          </Field>
          {formError && <Callout tone="critical">{formError}</Callout>}
          <div className="flex gap-2">
            <Button type="submit" size="sm" disabled={isSubmitting} data-testid="control-save">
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
