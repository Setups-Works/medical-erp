"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { DoseSettings } from "@meno/api-client";
import { Button, Callout, Card, Checkbox, Field, Input } from "@meno/ui";
import { templateName } from "@meno/validation";
import { problemMessage } from "@/lib/problem";
import { useDoseSettings, useSaveDoseSettings } from "../doseQueries";

/** NTF-06: whether reminders are sent, with which approved template (name, medicine, time) and whether the medicine is named. Off until switched on. */
export function DoseSettingsCard({ canManage }: { canManage: boolean }) {
  const current = useDoseSettings(true);
  if (!current.data) return null;
  return <Form key={JSON.stringify(current.data)} settings={current.data} canManage={canManage} />;
}

function Form({ settings, canManage }: { settings: DoseSettings; canManage: boolean }) {
  const save = useSaveDoseSettings();
  const [enabled, setEnabled] = useState(settings.enabled ?? false);
  const [template, setTemplate] = useState(settings.template ?? "");
  const [named, setNamed] = useState(settings.nameMedicine ?? false);
  const [error, setError] = useState<string | undefined>();
  const submit = () => {
    if (enabled && !template.trim()) return setError("Name the approved template for the reminder.");
    if (template.trim() && !templateName.safeParse(template.trim()).success) return setError("Use small letters, numbers and _.");
    setError(undefined);
    save.mutate({ enabled, template: template.trim() || undefined, nameMedicine: named }, { onSuccess: () => toast.success("Saved.") });
  };
  return (
    <Card className="flex max-w-xl flex-col gap-3 p-4" data-testid="dose-settings">
      <h2 className="text-[13.5px] font-medium text-ink">Sending</h2>
      {!settings.sealingReady && <Callout tone="warning">Encryption for sensitive data isn&rsquo;t set up on this server, so reminders can&rsquo;t be added yet.</Callout>}
      {!settings.whatsappConnected && <Callout tone="info">WhatsApp isn&rsquo;t connected yet; nothing is sent until it is.</Callout>}
      {save.isError && <Callout tone="critical">{problemMessage(save.error, "Couldn’t save the settings.")}</Callout>}
      <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={enabled} onChange={(e) => setEnabled(e.target.checked)} disabled={!canManage} data-testid="dose-enabled" />Send dose reminders</label>
      <Field label="Approved template" hint="Its placeholders are: name, medicine, time." error={error}><Input value={template} onChange={(e) => setTemplate(e.target.value)} disabled={!canManage} data-testid="dose-template" /></Field>
      <label className="flex items-start gap-2 text-[13.5px] text-ink-2"><Checkbox checked={named} onChange={(e) => setNamed(e.target.checked)} disabled={!canManage} data-testid="dose-named" />Name the medicine in the message (otherwise it says &ldquo;your medicine&rdquo;)</label>
      {canManage && <div><Button onClick={submit} loading={save.isPending} data-testid="dose-settings-save">Save settings</Button></div>}
    </Card>
  );
}
