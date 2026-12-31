"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { OnboardingHelper, PlatformHelpCall } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, Input, Select, Textarea, formatDate, isoDateInZone } from "@marunthagam/ui";
import { helpCallOutcome, helpCallSchedule, type HelpCallOutcomeValues, type HelpCallScheduleValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { ZONE, helpCallWhen, timeOfDay, timeInZone } from "../onboardingLabels";
import { useCloseHelpCall, useScheduleHelpCall } from "../onboardingQueries";

/** One set-up call: give it a helper and a time (the owner is emailed), or finish it with a note for staff. */
export function HelpCallForm({ call: first, helpers, onDone }: { call: PlatformHelpCall; helpers: OnboardingHelper[]; onDone: () => void }) {
  const [call, setCall] = useState(first);
  const [told, setTold] = useState<string | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const schedule = useScheduleHelpCall();
  const close = useCloseHelpCall();
  const plan = useForm<HelpCallScheduleValues>({
    resolver: zodResolver(helpCallSchedule),
    defaultValues: {
      helperId: call.helperId ?? "",
      date: call.scheduledAt ? isoDateInZone(ZONE, new Date(call.scheduledAt)) : (call.preferredDate ?? ""),
      time: call.scheduledAt ? timeInZone(call.scheduledAt) : "",
    },
  });
  const finish = useForm<HelpCallOutcomeValues>({ resolver: zodResolver(helpCallOutcome), defaultValues: { outcome: "" } });
  const target = { id: call.id ?? "", version: call.version ?? 0 };

  const arrange = plan.handleSubmit(async (body) => {
    setFormError(null);
    try {
      const saved = await schedule.mutateAsync({ ...target, body });
      if (saved.call) setCall(saved.call);
      setTold(saved.emailedTo ? `Saved. The owner is emailed at ${saved.emailedTo}.` : `Saved, but the owner was not emailed: ${saved.notEmailed} Tell them yourself.`);
    } catch (e) {
      setFormError(applyApiError(e, plan.setError));
    }
  });
  const done = finish.handleSubmit(async ({ outcome }) => {
    setFormError(null);
    try {
      await close.mutateAsync({ ...target, outcome });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, finish.setError));
    }
  });

  return (
    <div className="flex flex-col gap-6" data-testid="help-call-panel">
      <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-[13px]">
        <dt className="text-ink-3">Phone</dt>
        <dd className="font-mono text-ink">{call.phone}</dd>
        <dt className="text-ink-3">Asked for</dt>
        <dd className="text-ink">{`${formatDate(call.preferredDate ?? "")}, ${timeOfDay(call.window)}`}</dd>
        {call.language && (<><dt className="text-ink-3">Language</dt><dd className="text-ink">{timeOfDay(call.language)}</dd></>)}
        {call.note && (<><dt className="text-ink-3">Note</dt><dd className="min-w-0 break-words text-ink">{call.note}</dd></>)}
        {call.scheduledAt && (<><dt className="text-ink-3">Arranged</dt><dd className="text-ink" data-testid="help-call-when">{`${helpCallWhen(call.scheduledAt)} with ${call.helperName}`}</dd></>)}
      </dl>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <form onSubmit={arrange} noValidate className="flex flex-col gap-3">
        <h3 className="text-[13.5px] font-medium text-ink">{call.scheduledAt ? "Move the call" : "Arrange the call"}</h3>
        <Field label="Who calls" error={plan.formState.errors.helperId?.message} required>
          <Controller control={plan.control} name="helperId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} placeholder="Choose a helper" options={helpers.map((h) => ({ value: h.id ?? "", label: h.name ?? "" }))} />} />
        </Field>
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Day" error={plan.formState.errors.date?.message} required>
            <Controller control={plan.control} name="date" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} min={isoDateInZone(ZONE)} placeholder="Pick a day" />} />
          </Field>
          <Field label="Time (India)" hint="24-hour clock, for example 15:30." error={plan.formState.errors.time?.message} required>
            <Input placeholder="15:30" inputMode="numeric" maxLength={5} className="font-mono" data-testid="help-call-time" {...plan.register("time")} />
          </Field>
        </div>
        <div className="flex flex-wrap items-center gap-3">
          <Button type="submit" loading={schedule.isPending} data-testid="help-call-schedule">Save and email the owner</Button>
        </div>
        {told && <p role="status" className="text-[13px] text-ink-3">{told}</p>}
      </form>
      <form onSubmit={done} noValidate className="flex flex-col gap-3 border-t border-line pt-4">
        <h3 className="text-[13.5px] font-medium text-ink">Finish the request</h3>
        <Field label="What happened" error={finish.formState.errors.outcome?.message} hint="For our team only. No passwords or patient details." required>
          <Textarea rows={3} maxLength={300} data-testid="help-call-outcome" {...finish.register("outcome")} />
        </Field>
        <div><Button type="submit" variant="outline" loading={close.isPending} data-testid="help-call-close">Mark as finished</Button></div>
      </form>
    </div>
  );
}
