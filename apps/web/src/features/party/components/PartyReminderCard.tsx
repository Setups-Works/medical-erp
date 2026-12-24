"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Button, Callout, Card, Checkbox, Field, Input, Skeleton } from "@marunthagam/ui";
import { parseReminderDays, partyReminderForm, type PartyReminderFormValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError } from "@/lib/problem";
import { useClearReminders, useReminders, useSetReminders } from "../taxQueries";

const dayText = (days: number[]) => [...days].sort((a, b) => b - a).join(", ");

/**
 * When to remind about this party's bills (PTY-21). A reminder goes to your team, and for a customer with a phone also by
 * SMS; a supplier is never messaged. Hidden while the tenant setting is off.
 */
export function PartyReminderCard({ id, customer }: { id: string; customer: boolean }) {
  const permissions = usePermissions();
  const reminders = useReminders(id);
  const set = useSetReminders(id);
  const clear = useClearReminders(id);
  const [editing, setEditing] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const d = reminders.data;
  const form = useForm<PartyReminderFormValues>({ resolver: zodResolver(partyReminderForm), values: { days: d?.daysBefore?.length ? dayText(d.daysBefore) : "7, 3, 0", overdueEveryDays: d?.overdueEveryDays ? String(d.overdueEveryDays) : "", viaInApp: d?.configured ? (d.viaInApp ?? true) : true, viaSms: d?.viaSms ?? false, viaEmail: d?.viaEmail ?? false, viaWhatsapp: d?.viaWhatsapp ?? false, whatsappOptIn: d?.whatsappOptIn ?? false } });
  const { errors } = form.formState;
  if (reminders.isPending) return <Skeleton className="h-16" />;
  if (reminders.isError || !d?.featureOn) return null;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await set.mutateAsync({ daysBefore: parseReminderDays(v.days), overdueEveryDays: v.overdueEveryDays ? Number(v.overdueEveryDays) : undefined, viaInApp: v.viaInApp, viaSms: v.viaSms, viaEmail: v.viaEmail, viaWhatsapp: v.viaWhatsapp, whatsappOptIn: v.whatsappOptIn, version: d.configured ? (d.version ?? 0) : undefined });
      setEditing(false);
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { PARTY_REMINDER_DAYS_INVALID: "days", PARTY_REMINDER_CHANNEL_REQUIRED: "viaInApp", PARTY_REMINDER_PHONE_REQUIRED: "viaSms", PARTY_REMINDER_EMAIL_REQUIRED: "viaEmail", PARTY_REMINDER_WHATSAPP_CONSENT_REQUIRED: "whatsappOptIn", PARTY_REMINDER_OVERDUE_INVALID: "overdueEveryDays" }));
    }
  });

  return (
    <Card className="flex flex-col gap-3" data-testid="party-reminders">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-[13.5px] font-medium text-ink">Payment reminders</h2>
        {permissions.has("party.reminder.manage") && !editing && (
          <div className="flex gap-1">
            {d.configured && <Button variant="ghost" size="sm" loading={clear.isPending} onClick={() => clear.mutate(d.version ?? 0)} data-testid="reminders-clear">Remove</Button>}
            <Button variant="outline" size="sm" onClick={() => setEditing(true)} data-testid="reminders-edit">{d.configured ? "Change" : "Set up"}</Button>
          </div>
        )}
      </div>
      {editing ? (
        <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="reminders-form">
          {formError && <Callout tone="critical">{formError}</Callout>}
          <Field label="Days before the due date" error={errors.days?.message} hint="For example 7, 3, 0. Zero means on the day.">
            <Input data-testid="reminders-days" {...form.register("days")} />
          </Field>
          <Field label="Repeat after the due date every (days)" error={errors.overdueEveryDays?.message} optional hint={`While a bill stays unpaid; at most ${d.overdueMaxSends ?? 4} times.`}>
            <Input inputMode="numeric" maxLength={2} data-testid="reminders-overdue" {...form.register("overdueEveryDays")} />
          </Field>
          <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
            <Checkbox className="mt-0.5" data-testid="reminders-inapp" {...form.register("viaInApp")} />
            <span>Tell my team (notification)</span>
          </label>
          {errors.viaInApp?.message && <p className="text-[12px] text-critical">{errors.viaInApp.message}</p>}
          {customer && (
            <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
              <Checkbox className="mt-0.5" disabled={!d.smsAvailable} data-testid="reminders-sms" {...form.register("viaSms")} />
              <span>{d.smsAvailable ? "Send the customer an SMS" : "Send the customer an SMS (SMS isn't set up for this business)"}</span>
            </label>
          )}
          {customer && (
            <>
              <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
                <Checkbox className="mt-0.5" disabled={!d.emailAvailable || !d.hasEmail} data-testid="reminders-email" {...form.register("viaEmail")} />
                <span>{!d.emailAvailable ? "Email the customer (email isn't set up for this business)" : !d.hasEmail ? "Email the customer (add an email to the main contact first)" : "Email the customer"}</span>
              </label>
              <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
                <Checkbox className="mt-0.5" disabled={!d.whatsappAvailable || !d.hasPhone} data-testid="reminders-whatsapp" {...form.register("viaWhatsapp")} />
                <span>{d.whatsappAvailable ? "Send the customer a WhatsApp message" : "Send the customer a WhatsApp message (WhatsApp isn't set up for this business)"}</span>
              </label>
              {form.watch("viaWhatsapp") && (
                <label className="flex min-h-8 cursor-pointer items-start gap-2 pl-6 text-[13px] text-ink pointer-coarse:min-h-10">
                  <Checkbox className="mt-0.5" data-testid="reminders-optin" {...form.register("whatsappOptIn")} />
                  <span>The customer agreed to receive WhatsApp messages from us</span>
                </label>
              )}
              {errors.whatsappOptIn?.message && <p className="text-[12px] text-critical">{errors.whatsappOptIn.message}</p>}
            </>
          )}
          <div className="flex gap-2">
            <Button type="submit" size="sm" loading={set.isPending} data-testid="reminders-save">Save</Button>
            <Button type="button" variant="ghost" size="sm" onClick={() => setEditing(false)}>Cancel</Button>
          </div>
        </form>
      ) : d.configured ? (
        <p className="text-[13.5px] text-ink" data-testid="reminders-summary">
          {`${(d.daysBefore ?? []).map((n) => (n === 0 ? "on the due date" : `${n} days before`)).join(", ")}${d.overdueEveryDays ? `, then every ${d.overdueEveryDays} days after` : ""} · ${[d.viaInApp ? "team notice" : "", d.viaSms ? "SMS" : "", d.viaEmail ? "email" : "", d.viaWhatsapp ? "WhatsApp" : ""].filter(Boolean).join(", ")}`}
        </p>
      ) : (
        <p className="text-[13px] text-ink-3">No reminders are set for this {customer ? "customer" : "supplier"}.</p>
      )}
    </Card>
  );
}
