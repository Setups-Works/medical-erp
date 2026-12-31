"use client";

import { useState } from "react";
import type { SmsTemplateView } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Select } from "@marunthagam/ui";
import { smsTestForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useSendSmsTest } from "../queries";

/** Sends a live template to a mobile with the word "Sample" in each variable, and shows what happened. */
export function SmsTestSheet({ open, templates, onClose }: { open: boolean; templates: SmsTemplateView[]; onClose: () => void }) {
  return (
    <FormSheet open={open} title="Send a test" onClose={onClose}>
      {open && <TestForm templates={templates} />}
    </FormSheet>
  );
}

function TestForm({ templates }: { templates: SmsTemplateView[] }) {
  const send = useSendSmsTest();
  const [templateId, setTemplate] = useState(templates[0]?.id ?? "");
  const [to, setTo] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const submit = () => {
    const found: Record<string, string> = {};
    const check = smsTestForm.safeParse({ templateId, to });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    send.mutate({ templateId, to: to.trim() }, { onError: (e) => setError(problemMessage(e, "Couldn’t send the test.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="sms-test-form">
      {error && <Callout tone="critical" data-testid="sms-test-error">{error}</Callout>}
      {send.data && (send.data.status === "SENT" ? <Callout tone="success" data-testid="sms-test-sent">Sent. It should reach the phone in a moment.</Callout> : <Callout tone="critical" data-testid="sms-test-failed">It did not go out: {send.data.error}</Callout>)}
      <Field label="Template" error={errors.templateId} required><Select value={templateId} onValueChange={setTemplate} options={templates.map((t) => ({ value: t.id ?? "", label: t.name ?? "" }))} placeholder="Choose" data-testid="sms-test-template" /></Field>
      <Field label="Send to" error={errors.to} required hint="A 10-digit mobile number."><Input inputMode="numeric" value={to} onChange={(e) => setTo(e.target.value)} maxLength={10} data-testid="sms-test-to" /></Field>
      <div className="flex justify-end"><Button onClick={submit} loading={send.isPending} data-testid="sms-test-send">Send test</Button></div>
    </div>
  );
}
