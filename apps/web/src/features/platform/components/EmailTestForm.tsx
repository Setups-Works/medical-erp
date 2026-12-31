"use client";

import { useState } from "react";
import { Button, Callout, Field, Input } from "@marunthagam/ui";
import { emailTestAddress, type EmailTemplateDraftValues } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useSendTestEmail } from "../emailTemplateQueries";
import { usePlatformStaff } from "../session";

/** Sends what is typed now, saved or not, with sample values. Starts with the staff member's own address. */
export function EmailTestForm({ code, draft, enabled }: { code: string; draft: EmailTemplateDraftValues | null; enabled: boolean }) {
  const [to, setTo] = useState(usePlatformStaff()?.email ?? "");
  const [error, setError] = useState<string | null>(null);
  const send = useSendTestEmail();
  const onSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const address = emailTestAddress.safeParse(to);
    setError(address.success ? null : (address.error.issues[0]?.message ?? null));
    if (address.success && draft) send.mutate({ code, to: address.data, values: draft });
  };
  if (!enabled) return null;
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-4 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="email-test-form">
      <div className="flex flex-wrap items-end gap-2">
        <div className="min-w-0 flex-1 basis-56">
          <Field label="Send a test to" error={error ?? undefined}>
            <Input type="email" autoComplete="off" value={to} onChange={(e) => setTo(e.target.value)} data-testid="email-test-to" />
          </Field>
        </div>
        <Button type="submit" variant="outline" disabled={send.isPending || !draft} data-testid="email-test-send">Send test</Button>
      </div>
      {send.isSuccess && <Callout tone="success">{`Test sent to ${send.variables.to}.`}</Callout>}
      {send.isError && <Callout tone="critical">{problemMessage(send.error, "The test email could not be sent.")}</Callout>}
    </form>
  );
}
