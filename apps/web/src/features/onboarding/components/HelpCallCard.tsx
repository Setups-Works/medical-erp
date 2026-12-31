"use client";

import { useMemo, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { HelpView } from "@marunthagam/api-client";
import { Button, Callout, Card, ConfirmDialog, DatePicker, Field, Input, Select, Textarea, formatDateLong, isoDateInZone } from "@marunthagam/ui";
import { HELP_CALL_NOTE_MAX, callRequestForm, type CallRequestFormInput, type CallRequestFormValues } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { addDaysIso, formatInstantInZone, formatPhone } from "../help";
import { useCancelCall, useRequestCall } from "../queries";

const CODE_FIELDS = { TENANCY_HELP_CALL_DATE_INVALID: "preferredDate", TENANCY_HELP_CALL_WINDOW_INVALID: "window", TENANCY_OPTION_INVALID: "language" } as const;
const NO_LANGUAGE = "NONE";

/** Card 1: ask for a set-up call (a day, a time of day, a phone, a short note), or see and cancel the open request. */
export function HelpCallCard({ help, canManage }: { help: HelpView; canManage: boolean }) {
  const call = help.callRequest;
  return (
    <Card className="flex flex-col gap-4" data-testid="help-call">
      <div>
        <h2 className="text-[15px] font-medium text-ink">Book a set-up call</h2>
        <p className="mt-1 text-[13.5px] text-ink-2">Tell us when you would like a call and on which number.</p>
      </div>
      {!call && <p className="text-[13px] text-ink-3">Someone from Marunthagam picks a time close to what you ask for. You see it here and get an email.</p>}
      {call ? <OpenCall help={help} canManage={canManage} /> : canManage ? <CallForm help={help} /> : <p className="text-[13.5px] text-ink-3">Only the owner can ask for a call.</p>}
    </Card>
  );
}

function OpenCall({ help, canManage }: { help: HelpView; canManage: boolean }) {
  const call = help.callRequest!;
  const cancel = useCancelCall();
  const [confirm, setConfirm] = useState(false);
  const zone = help.limits?.timeZone ?? "Asia/Kolkata";
  const language = help.limits?.languages?.find((l) => l.code === call.language)?.label;
  return (
    <div className="flex flex-col gap-3" data-testid="help-call-open">
      <Callout tone="success" title={call.scheduledAt ? "Call arranged" : "Call requested"}>
        {call.scheduledAt ? `${call.helperName ?? "Marunthagam"} will call you on ${formatInstantInZone(call.scheduledAt, zone)}.` : `Asked on ${formatInstantInZone(call.requestedAt, zone)}.`}
      </Callout>
      <dl className="grid gap-x-6 gap-y-2 text-[13.5px] sm:grid-cols-[10rem_1fr]">
        <dt className="text-ink-3">{call.scheduledAt ? "You asked for" : "Day"}</dt>
        <dd className="text-ink">{formatDateLong(call.preferredDate)}</dd>
        <dt className="text-ink-3">Time of day</dt>
        <dd className="text-ink">{call.windowLabel}</dd>
        <dt className="text-ink-3">Phone</dt>
        <dd className="text-ink">{formatPhone(call.phone)}</dd>
        {language && (
          <>
            <dt className="text-ink-3">Language</dt>
            <dd className="text-ink">{language}</dd>
          </>
        )}
        {call.note && (
          <>
            <dt className="text-ink-3">Note</dt>
            <dd className="min-w-0 break-words text-ink">{call.note}</dd>
          </>
        )}
      </dl>
      {cancel.isError && <Callout tone="critical">{problemMessage(cancel.error, "Couldn't cancel the request.")}</Callout>}
      {canManage && (
        <div>
          <Button variant="outline" onClick={() => setConfirm(true)} data-testid="help-call-cancel">
            Cancel this request
          </Button>
        </div>
      )}
      <ConfirmDialog
        open={confirm}
        onOpenChange={setConfirm}
        title="Cancel the call request?"
        description="The request is dropped. You can ask for a call again whenever you like."
        confirmLabel="Cancel request"
        cancelLabel="Keep it"
        tone="destructive"
        pending={cancel.isPending}
        onConfirm={() => cancel.mutate({ id: call.id ?? "", version: call.version ?? 0 }, { onSettled: () => setConfirm(false) })}
      />
    </div>
  );
}

function CallForm({ help }: { help: HelpView }) {
  const limits = help.limits;
  const zone = limits?.timeZone ?? "Asia/Kolkata";
  const minDate = isoDateInZone(zone);
  const maxDate = addDaysIso(minDate, limits?.maxAdvanceDays ?? 0);
  const windows = limits?.callWindows ?? [];
  const schema = useMemo(() => callRequestForm({ windowCodes: windows.map((w) => w.code ?? ""), minDate, maxDate }), [windows, minDate, maxDate]);
  const request = useRequestCall();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<CallRequestFormInput, unknown, CallRequestFormValues>({
    resolver: zodResolver(schema),
    defaultValues: { preferredDate: "", window: "", phone: "", language: NO_LANGUAGE, note: "" },
  });
  const errors = form.formState.errors;
  const noteLength = form.watch("note")?.length ?? 0;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await request.mutateAsync({ preferredDate: v.preferredDate, window: v.window, phone: v.phone, language: v.language && v.language !== NO_LANGUAGE ? v.language : undefined, note: v.note || undefined });
      form.reset();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, CODE_FIELDS));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="help-call-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Day you would like the call" error={errors.preferredDate?.message} hint={`From today to ${formatDateLong(maxDate)}.`} required>
          <Controller control={form.control} name="preferredDate" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} min={minDate} max={maxDate} placeholder="Pick a day" />} />
        </Field>
        <Field label="Time of day" error={errors.window?.message} required>
          <Controller control={form.control} name="window" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} placeholder="Choose a time" options={windows.map((w) => ({ value: w.code ?? "", label: w.label ?? w.code ?? "" }))} />} />
        </Field>
        <Field label="Phone number to call" error={errors.phone?.message} required>
          <Input prefix="+91" type="tel" inputMode="numeric" autoComplete="tel-national" {...form.register("phone")} />
        </Field>
        <Field label="Language" error={errors.language?.message} optional>
          <Controller
            control={form.control}
            name="language"
            render={({ field }) => (
              <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={[{ value: NO_LANGUAGE, label: "No preference" }, ...(limits?.languages ?? []).map((l) => ({ value: l.code ?? "", label: l.label ?? l.code ?? "" }))]} />
            )}
          />
        </Field>
      </div>
      <Field label="Note" error={errors.note?.message} hint={`${noteLength} of ${HELP_CALL_NOTE_MAX} characters. Please do not write passwords or patient details.`} optional>
        <Textarea rows={3} maxLength={HELP_CALL_NOTE_MAX + 50} {...form.register("note")} />
      </Field>
      <div>
        <Button type="submit" loading={request.isPending} data-testid="help-call-submit">
          Ask for a call
        </Button>
      </div>
    </form>
  );
}
