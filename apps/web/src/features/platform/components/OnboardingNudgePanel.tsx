"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { OnboardingNudges } from "@marunthagam/api-client";
import { Button, Callout, Field, Select, Skeleton, formatInstantInZone } from "@marunthagam/ui";
import { onboardingNudge, type OnboardingNudgeForm, type OnboardingNudgeValues } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useOnboardingNudges, useSendNudge } from "../onboardingQueries";

const INDIA = "Asia/Kolkata";

/** The messages that fit where the business is, shown as the owner will read them, and what was sent before. */
export function OnboardingNudgePanel({ tenantId }: { tenantId: string }) {
  const nudges = useOnboardingNudges(tenantId);
  if (nudges.isError) return <Callout tone="critical">{problemMessage(nudges.error, "Couldn't load the messages.")}</Callout>;
  if (nudges.isPending) return <Skeleton className="h-40" />;
  const n = nudges.data;
  const history = n.history ?? [];
  return (
    <div className="flex flex-col gap-4">
      {(n.templates ?? []).length === 0 ? (
        <p className="text-[13px] text-ink-3">This business has finished set-up, so there is nothing to remind it about.</p>
      ) : n.nextAllowedAt ? (
        <Callout data-testid="nudge-wait">{`A message went out recently. You can send the next one from ${formatInstantInZone(n.nextAllowedAt, INDIA)}.`}</Callout>
      ) : (
        <NudgeForm tenantId={tenantId} nudges={n} />
      )}
      {history.length > 0 && (
        <ul className="flex flex-col divide-y divide-line border-t border-line text-[13px]" aria-label="Messages sent" data-testid="nudge-history">
          {history.map((h) => (
            <li key={h.id} className="py-2">
              <p className="text-ink">{h.templateLabel}</p>
              <p className="text-[12.5px] text-ink-3">{`${h.channel === "WHATSAPP" ? "WhatsApp" : "Email"} to ${h.sentTo} · ${h.sentBy} · ${formatInstantInZone(h.sentAt, INDIA)}`}</p>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function NudgeForm({ tenantId, nudges }: { tenantId: string; nudges: OnboardingNudges }) {
  const templates = nudges.templates ?? [];
  const channels = nudges.channels ?? [];
  const usable = channels.filter((c) => !c.unavailable);
  const send = useSendNudge(tenantId);
  // One id per form: a double click or a retry after a lost answer sends nothing twice.
  const [id] = useState(() => crypto.randomUUID());
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<OnboardingNudgeForm, unknown, OnboardingNudgeValues>({
    resolver: zodResolver(onboardingNudge),
    defaultValues: { template: templates[0]?.template ?? "", channel: usable[0]?.code ?? "" },
  });
  const { errors, isSubmitting } = form.formState;
  const shown = templates.find((t) => t.template === form.watch("template"));
  const to = channels.find((c) => c.code === form.watch("channel"));

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await send.mutateAsync({ id, ...v });
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { PLATFORM_NUDGE_TEMPLATE_INVALID: "template", PLATFORM_NUDGE_CHANNEL_INVALID: "channel", PLATFORM_NUDGE_CHANNEL_OFF: "channel" }));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="nudge-form">
      <Field label="Message" error={errors.template?.message} required>
        <Controller control={form.control} name="template" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={templates.map((t) => ({ value: t.template ?? "", label: t.label ?? "" }))} data-testid="nudge-template" />} />
      </Field>
      {usable.length > 0 && (
        <Field label="Send by" error={errors.channel?.message} hint={to?.sendsTo ? `Goes to ${to.sendsTo}` : undefined} required>
          <Controller control={form.control} name="channel" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={usable.map((c) => ({ value: c.code ?? "", label: c.label ?? "" }))} data-testid="nudge-channel" />} />
        </Field>
      )}
      {channels.filter((c) => c.unavailable).map((c) => (
        <p key={c.code} className="text-[12.5px] text-ink-3">{c.unavailable}</p>
      ))}
      {shown && (
        <div className="rounded-card p-3 text-[13px] shadow-[inset_0_0_0_1px_var(--line)]" data-testid="nudge-preview">
          <p className="break-words font-medium text-ink">{shown.subject}</p>
          <p className="mt-2 whitespace-pre-line break-words text-ink-2">{shown.body}</p>
        </div>
      )}
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div>
        <Button type="submit" disabled={isSubmitting || usable.length === 0} data-testid="nudge-send">
          Send message
        </Button>
      </div>
    </form>
  );
}
