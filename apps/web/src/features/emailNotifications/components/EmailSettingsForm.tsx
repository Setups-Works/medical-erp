"use client";

import { useState } from "react";
import { isApiError, type EmailSettings } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input } from "@marunthagam/ui";
import { emailReplyTo, emailSenderName } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import type { useSaveEmailSettings } from "../queries";
import { EMAIL_KINDS, type EmailKind } from "../utils";

/**
 * The email choices. Read only without notification.email.manage (the API refuses the save anyway).
 * The screen owns `save`: this form is remounted when the settings version changes, and the outcome must outlive that.
 */
export function EmailSettingsForm({ settings, save }: { settings: EmailSettings; save: ReturnType<typeof useSaveEmailSettings> }) {
  const [enabled, setEnabled] = useState(Boolean(settings.enabled));
  const [kinds, setKinds] = useState<Record<EmailKind, boolean>>({ invoices: Boolean(settings.invoices), reports: Boolean(settings.reports), alerts: Boolean(settings.alerts) });
  const [senderName, setSenderName] = useState(settings.senderName ?? "");
  const [replyTo, setReplyTo] = useState(settings.replyTo ?? "");
  const [errors, setErrors] = useState<{ senderName?: string; replyTo?: string }>({});
  const formError = save.isError
    ? isApiError(save.error) && save.error.status === 409
      ? "Someone else changed this just now. The latest is shown; check it and save again."
      : problemMessage(save.error, "Couldn't save the email settings.")
    : null;

  function submit(e: React.FormEvent) {
    e.preventDefault();
    save.reset();
    const name = emailSenderName.safeParse(senderName);
    const reply = emailReplyTo.safeParse(replyTo);
    if (!name.success || !reply.success) {
      setErrors({ senderName: name.success ? undefined : name.error.issues[0]?.message, replyTo: reply.success ? undefined : reply.error.issues[0]?.message });
      return;
    }
    setErrors({});
    save.mutate({ version: settings.version ?? 0, enabled, senderName: name.data, replyTo: reply.data, ...kinds });
  }

  return (
    <form onSubmit={submit} className="flex max-w-2xl flex-col gap-5" noValidate data-testid="email-settings-form">
      <label className="flex items-start gap-3">
        <Checkbox className="mt-0.5" checked={enabled} onChange={(e) => setEnabled(e.target.checked)} data-testid="email-enabled" aria-label="Send emails" />
        <span className="flex flex-col">
          <span className="text-[13.5px] font-medium text-ink">Send emails for my business</span>
          <span className="text-[12.5px] text-ink-3">Off until you switch it on. Nothing is emailed while it is off.</span>
        </span>
      </label>

      <fieldset className="flex flex-col gap-3" disabled={!enabled}>
        <legend className="mb-1 text-[13.5px] font-medium text-ink">What may be emailed</legend>
        {EMAIL_KINDS.map((kind) => (
          <label key={kind.key} className="flex items-start gap-3">
            <Checkbox className="mt-0.5" checked={kinds[kind.key]} onChange={(e) => setKinds((k) => ({ ...k, [kind.key]: e.target.checked }))} data-testid={`email-kind-${kind.key}`} aria-label={`${kind.label} by email`} />
            <span className="flex flex-col">
              <span className="text-[13.5px] text-ink">{kind.label}</span>
              <span className="text-[12.5px] text-ink-3">{kind.description}</span>
            </span>
          </label>
        ))}
      </fieldset>

      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Sender name" hint="Shown as the sender, for example your pharmacy's name. Optional." error={errors.senderName}>
          <Input value={senderName} maxLength={settings.senderNameMax ?? 60} onChange={(e) => setSenderName(e.target.value)} data-testid="email-sender-name" />
        </Field>
        <Field label="Reply-to email" hint="Where replies go. Optional." error={errors.replyTo}>
          <Input type="email" inputMode="email" value={replyTo} maxLength={settings.emailMax ?? 254} onChange={(e) => setReplyTo(e.target.value)} data-testid="email-reply-to" />
        </Field>
      </div>
      <p className="text-[12.5px] text-ink-3">Emails are sent from Marunthagam&rsquo;s own address, with your sender name and reply-to on them.</p>

      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex items-center gap-3">
        <Button type="submit" disabled={save.isPending} data-testid="email-save">{save.isPending ? "Saving…" : "Save"}</Button>
        {save.isSuccess && <span className="text-[12.5px] text-ink-3" role="status">Saved</span>}
      </div>
    </form>
  );
}
