"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { PrivilegedAction } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Select, Textarea } from "@marunthagam/ui";
import { approvalRequest, type ApprovalRequestForm as FormValues, type ApprovalRequestValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useRequestApproval } from "../privilegedQueries";
import { useTenantSearch } from "../queries";

/** Ask a second person to approve a destructive action on one business. */
export function ApprovalRequestForm({ actions, onDone, onCancel }: { actions: PrivilegedAction[]; onDone: () => void; onCancel: () => void }) {
  const request = useRequestApproval();
  const [q, setQ] = useState("");
  const tenants = useTenantSearch(q.trim());
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<FormValues, unknown, ApprovalRequestValues>({ resolver: zodResolver(approvalRequest), defaultValues: { actionCode: "", subjectId: "", reason: "" } });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await request.mutateAsync(v);
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { PRIVILEGED_ACTION_NOT_FOUND: "actionCode", PLATFORM_TENANT_NOT_FOUND: "subjectId" }));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-4 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="approval-form">
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Action" error={errors.actionCode?.message} required>
          <Controller control={form.control} name="actionCode" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} placeholder="Choose" options={actions.map((a) => ({ value: a.code ?? "", label: a.label ?? "" }))} data-testid="approval-action" />} />
        </Field>
        <Field label="Find the business" hint="Type part of its name.">
          <Input autoComplete="off" value={q} onChange={(e) => setQ(e.target.value)} data-testid="approval-search" />
        </Field>
      </div>
      <Field label="Business" error={errors.subjectId?.message} required>
        <Controller control={form.control} name="subjectId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} placeholder="Choose" options={(tenants.data?.items ?? []).map((t) => ({ value: t.id ?? "", label: t.name ?? "" }))} data-testid="approval-business" />} />
      </Field>
      <Field label="Why" error={errors.reason?.message} required>
        <Textarea rows={2} data-testid="approval-reason" {...form.register("reason")} />
      </Field>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex gap-2">
        <Button type="submit" disabled={isSubmitting} data-testid="approval-save">
          Ask for approval
        </Button>
        <Button type="button" variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </form>
  );
}
