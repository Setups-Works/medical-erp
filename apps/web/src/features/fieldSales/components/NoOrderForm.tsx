"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { toast } from "sonner";
import type { FieldMe } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Select } from "@marunthagam/ui";
import { FIELD_NOTES_MAX, fieldOutcomeForm, type FieldOutcomeValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useSessionUser } from "@/lib/session";
import { useRecordVisit, useSavedDay } from "../queries";

type Props = { customer: { id: string; name: string }; branchId: string | undefined; outcomes: NonNullable<FieldMe["outcomes"]>; onSaved: () => void };

export function NoOrderForm({ customer, branchId, outcomes, onSaved }: Props) {
  const user = useSessionUser();
  const saved = useSavedDay();
  const record = useRecordVisit();
  const [id] = useState(() => crypto.randomUUID());
  const [error, setError] = useState<string | null>(null);
  const form = useForm<FieldOutcomeValues>({ resolver: zodResolver(fieldOutcomeForm), defaultValues: { outcome: "", notes: "" } });
  const { errors } = form.formState;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      const r = await record.mutateAsync({
        userId: user?.id ?? saved.data?.userId ?? "",
        customerName: customer.name,
        lines: [],
        request: { id, customerId: customer.id, branchId, visitedAt: new Date().toISOString(), outcome: v.outcome, notes: v.notes || undefined, takenOffline: false },
      });
      toast.success(r.visit ? "Visit saved." : "Visit saved on this phone. It is sent when you are online.");
      onSaved();
    } catch (e) {
      setError(applyApiError(e, form.setError, { FIELD_OUTCOME_INVALID: "outcome" }));
    }
  });
  return (
    <form noValidate onSubmit={(e) => void submit(e)} className="flex max-w-md flex-col gap-3" data-testid="field-no-order">
      {error && <Callout tone="critical">{error}</Callout>}
      <Field label="How did it end?" error={errors.outcome?.message} required>
        <Controller control={form.control} name="outcome" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} placeholder="Choose" options={outcomes.map((o) => ({ value: o.code ?? "", label: o.label ?? "" }))} />} />
      </Field>
      <Field label="Notes" error={errors.notes?.message} optional>
        <Input maxLength={FIELD_NOTES_MAX} {...form.register("notes")} />
      </Field>
      <Button type="submit" loading={record.isPending} className="self-start" data-testid="field-end-visit">
        Save visit
      </Button>
    </form>
  );
}
