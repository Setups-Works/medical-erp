"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { PlatformSubscriptionView } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, DatePicker, Field, Select } from "@marunthagam/ui";
import { subscriptionForm, type SubscriptionFormValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useAssignSubscription } from "../businessQueries";

const API_FIELDS = { SUBSCRIPTION_PLAN_REQUIRED: "planId", SUBSCRIPTION_DATES_INVALID: "endsOn" } as const;

/** Put a business on a plan or move it to another. The plan's limits are copied; empty end date = the plan's duration. */
export function SubscriptionForm({ tenantId, data }: { tenantId: string; data: PlatformSubscriptionView }) {
  const assign = useAssignSubscription(tenantId);
  const [formError, setFormError] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);
  const current = data.subscription;
  const options = (data.planOptions ?? []).map((p) => ({ value: p.id ?? "", label: `${p.name} (${p.code})` }));
  const form = useForm<SubscriptionFormValues>({
    resolver: zodResolver(subscriptionForm),
    defaultValues: { planId: current?.planId ?? "", startsOn: current?.startsOn ?? "", endsOn: current?.endsOn ?? "", trial: current?.trial ?? false },
  });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    setSaved(false);
    try {
      await assign.mutateAsync({
        version: current?.version,
        body: { planId: v.planId, startsOn: v.startsOn || undefined, endsOn: v.endsOn || undefined, trial: v.trial },
      });
      setSaved(true);
    } catch (e) {
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });

  if (options.length === 0) return <Callout tone="warning">No plan is on sale today. Add one in the plan catalogue first.</Callout>;

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="subscription-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      {saved && <Callout tone="success">Saved.</Callout>}
      <Field label="Plan" error={errors.planId?.message}>
        <Controller control={form.control} name="planId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={options} placeholder="Choose a plan" data-testid="subscription-plan" />} />
      </Field>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Starts on" hint="Empty: today." error={errors.startsOn?.message}>
          <Controller control={form.control} name="startsOn" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} placeholder="Today" />} />
        </Field>
        <Field label="Ends on" hint="Empty: the plan's duration." error={errors.endsOn?.message}>
          <Controller control={form.control} name="endsOn" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} min={form.watch("startsOn") || undefined} placeholder="Plan duration" />} />
        </Field>
      </div>
      <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
        <Checkbox className="mt-0.5" {...form.register("trial")} />
        <span>Trial</span>
      </label>
      <div className="flex justify-end">
        <Button type="submit" size="sm" loading={isSubmitting} data-testid="subscription-save">
          {current ? "Change plan" : "Put on plan"}
        </Button>
      </div>
    </form>
  );
}
