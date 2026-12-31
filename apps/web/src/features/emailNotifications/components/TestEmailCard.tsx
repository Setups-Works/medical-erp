"use client";

import { useState } from "react";
import { Button, Callout, Field, Input } from "@marunthagam/ui";
import { emailTestAddress } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useSendTestEmail } from "../queries";

/** Sends one short test message so the owner can see the sender name and reply-to arrive. */
export function TestEmailCard() {
  const send = useSendTestEmail();
  const [to, setTo] = useState("");
  const [error, setError] = useState<string | null>(null);

  function submit(e: React.FormEvent) {
    e.preventDefault();
    const parsed = emailTestAddress.safeParse(to);
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message ?? "Enter a valid email address.");
      return;
    }
    setError(null);
    send.mutate(parsed.data);
  }

  return (
    <section className="flex max-w-2xl flex-col gap-3" aria-labelledby="email-test-title" data-testid="email-test">
      <div>
        <h2 id="email-test-title" className="text-[14px] font-medium text-ink">Send a test email</h2>
        <p className="text-[12.5px] text-ink-3">Uses the saved sender name and reply-to. One test every 30 seconds.</p>
      </div>
      <form onSubmit={submit} className="flex flex-wrap items-end gap-3" noValidate>
        <div className="w-72 max-w-full">
          <Field label="Send it to" error={error ?? undefined}>
            <Input type="email" inputMode="email" value={to} onChange={(e) => setTo(e.target.value)} data-testid="email-test-to" />
          </Field>
        </div>
        <Button type="submit" variant="outline" disabled={send.isPending} data-testid="email-test-send">{send.isPending ? "Sending…" : "Send test"}</Button>
      </form>
      {send.isError && <Callout tone="critical">{problemMessage(send.error, "Couldn't send the test email.")}</Callout>}
      {send.isSuccess && (
        <Callout tone={send.data.serverConfigured ? "success" : "warning"} data-testid="email-test-result">
          {send.data.serverConfigured ? `Test email sent to ${send.data.sentTo}. It can take a minute to arrive.` : "Marunthagam has no mail server set up yet, so nothing was delivered."}
        </Callout>
      )}
    </section>
  );
}
