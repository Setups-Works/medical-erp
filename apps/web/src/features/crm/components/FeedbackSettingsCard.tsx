"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { FeedbackSettings } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, Field, Input } from "@marunthagam/ui";
import { feedbackSettingsForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useFeedbackSettings, useSaveFeedbackSettings } from "../feedbackQueries";
import { TemplatePicker } from "./TemplatePicker";

/** ENG-02: put a private feedback link on the WhatsApp bill. Off until switched on; needs an approved template with four placeholders: name, bill number, total, link. */
export function FeedbackSettingsCard({ canManage }: { canManage: boolean }) {
  const current = useFeedbackSettings(true);
  if (!current.data) return null;
  return <Form key={JSON.stringify(current.data)} settings={current.data} canManage={canManage} />;
}

function Form({ settings, canManage }: { settings: FeedbackSettings; canManage: boolean }) {
  const save = useSaveFeedbackSettings();
  const [enabled, setEnabled] = useState(settings.enabled ?? false);
  const [template, setTemplate] = useState(settings.template ?? "bill_feedback");
  const [days, setDays] = useState(String(settings.linkDays ?? 30));
  const [question, setQuestion] = useState(settings.question ?? "");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const submit = () => {
    const check = feedbackSettingsForm.safeParse({ enabled, template, linkDays: days, question });
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    save.mutate({ enabled, template: template.trim() || undefined, linkDays: Number(days), question: question.trim() }, { onSuccess: () => toast.success("Saved.") });
  };
  return (
    <Card className="flex max-w-xl flex-col gap-3 p-4" data-testid="fb-settings">
      <h2 className="text-[13.5px] font-medium text-ink">Feedback link on bills</h2>
      {save.isError && <Callout tone="critical">{problemMessage(save.error, "Couldn’t save the settings.")}</Callout>}
      <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={enabled} onChange={(e) => setEnabled(e.target.checked)} disabled={!canManage} data-testid="fb-enabled" />Send a feedback link with bills shared on WhatsApp</label>
      <TemplatePicker label="Bill message with the link (used instead of the bill message)" readyMade="bill_feedback" value={template} onChange={setTemplate} error={errors.template} disabled={!canManage} data-testid="fb-template" />
      <Field label="The link stays open for (days)" error={errors.linkDays}><Input inputMode="numeric" value={days} onChange={(e) => setDays(e.target.value)} disabled={!canManage} data-testid="fb-days" /></Field>
      <Field label="Question the customer sees" error={errors.question}><Input value={question} onChange={(e) => setQuestion(e.target.value)} disabled={!canManage} data-testid="fb-question" /></Field>
      {canManage && <div><Button onClick={submit} loading={save.isPending} data-testid="fb-settings-save">Save settings</Button></div>}
    </Card>
  );
}
