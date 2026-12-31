"use client";

import { useState } from "react";
import Link from "next/link";
import { toast } from "sonner";
import type { AssistantSettings } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, DataTable, Field, Input, PageHeader, Skeleton, formatCount, formatDate, type TableColumn } from "@marunthagam/ui";
import { assistantSettingsForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useAssistantSettings, useSaveAssistantSettings } from "../queries";

/**
 * Assistant settings (/admin/assistant; AIA-08, AIA-10, AIA-11): read the privacy notice and accept it to switch the assistant on, say whether party names may be sent, set how many questions a person may ask a day,
 * and see what was used. Every change is recorded in the audit log. Needs assistant.settings.manage.
 */
export function AssistantSettingsScreen() {
  const permissions = usePermissions();
  const canManage = permissions.has("assistant.settings.manage");
  const settings = useAssistantSettings(canManage);
  const header = <PageHeader eyebrow="Administration" title="Assistant settings" description="The privacy notice, the switch, limits and usage of the assistant." />;
  if (!permissions.isPending && !canManage) return <div className="flex flex-col gap-4">{header}<Callout tone="warning">Only the business owner can change the assistant.</Callout></div>;
  return (
    <div className="flex max-w-3xl flex-col gap-4">
      {header}
      {settings.isError && <Callout tone="critical">{problemMessage(settings.error, "Couldn’t load the settings.")}</Callout>}
      {settings.data ? <Form key={settings.data.version ?? -1} s={settings.data} /> : !settings.isError && <Skeleton className="h-64" />}
    </div>
  );
}

type UserRow = NonNullable<NonNullable<AssistantSettings["usage"]>["byUser"]>[number];

function Form({ s }: { s: AssistantSettings }) {
  const save = useSaveAssistantSettings();
  const [enabled, setEnabled] = useState(s.enabled ?? false);
  const [accepted, setAccepted] = useState(s.noticeAccepted ?? false);
  const [names, setNames] = useState(s.sendPartyNames ?? false);
  const [quota, setQuota] = useState(s.dailyQuota ? String(s.dailyQuota) : "");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const check = assistantSettingsForm(s.planQuota ?? 0).safeParse({ enabled, accepted, dailyQuota: quota });
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    save.mutate({ version: s.version ?? undefined, body: { enabled, acceptNoticeVersion: accepted && !s.noticeAccepted ? s.noticeVersion : undefined, sendPartyNames: names, dailyQuota: quota ? Number(quota) : undefined } },
      { onSuccess: () => toast.success("Saved."), onError: (e) => setError(problemMessage(e, "Couldn’t save. Try again.")) });
  };
  const u = s.usage;
  const columns: TableColumn<UserRow>[] = [
    { key: "name", header: "Person", cell: (r) => r.name },
    { key: "q", header: "Questions", numeric: true, cell: (r) => formatCount(r.questions ?? 0) },
    { key: "in", header: "Tokens in", numeric: true, cell: (r) => formatCount(r.tokensIn ?? 0) },
    { key: "out", header: "Tokens out", numeric: true, cell: (r) => formatCount(r.tokensOut ?? 0) },
  ];
  return (
    <div className="flex flex-col gap-4" data-testid="ai-settings">
      {!s.providerReady && <Callout tone="warning" data-testid="ai-no-provider">No AI provider is set up on this server, so questions can&rsquo;t be answered yet.</Callout>}
      {error && <Callout tone="critical" data-testid="ai-error">{error}</Callout>}
      <Card className="flex flex-col gap-3 p-4">
        <h2 className="text-[13.5px] font-medium text-ink">Privacy notice ({s.noticeVersion})</h2>
        <p className="text-[13px] text-ink-2" data-testid="ai-notice">{s.notice}</p>
        {s.noticeAccepted && s.consentAt && <p className="text-[12.5px] text-ink-3">Accepted on {formatDate(s.consentAt.slice(0, 10))}{s.consentBy ? ` by ${s.consentBy}` : ""}.</p>}
        <label className="flex items-start gap-2 text-[13.5px] text-ink-2"><Checkbox checked={accepted} onChange={(e) => setAccepted(e.target.checked)} disabled={s.noticeAccepted} data-testid="ai-accept" />I have read this notice and accept it for my business</label>
        {errors.accepted && <p role="alert" className="text-[12.5px] text-critical">{errors.accepted}</p>}
        <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={enabled} onChange={(e) => setEnabled(e.target.checked)} data-testid="ai-enabled" />The assistant is switched on</label>
        <label className="flex items-start gap-2 text-[13.5px] text-ink-2"><Checkbox checked={names} onChange={(e) => setNames(e.target.checked)} data-testid="ai-names" />Allow supplier and retailer names to be sent (patient and doctor names are never sent)</label>
        <Field label={`Questions a person may ask a day (up to ${s.planQuota}; empty = ${s.planQuota})`} error={errors.dailyQuota}><Input inputMode="numeric" value={quota} onChange={(e) => setQuota(e.target.value)} data-testid="ai-quota" /></Field>
        <p className="text-[12.5px] text-ink-3">The business may ask up to {s.perMinute} questions a minute.</p>
        <div className="flex flex-wrap items-center gap-3">
          <Button onClick={submit} loading={save.isPending} data-testid="ai-save">Save settings</Button>
          {s.enabled && <Link className="text-[13px] underline" href="/assistant/">Open the assistant</Link>}
          <Link className="text-[13px] underline" href="/admin/assistant/documents/">Documents it can search</Link>
        </div>
      </Card>
      <Card className="flex flex-col gap-2 p-4" data-testid="ai-usage">
        <h2 className="text-[13.5px] font-medium text-ink">Usage this month</h2>
        <p className="text-[13px] text-ink-2">{formatCount(u?.questionsThisMonth ?? 0)} questions ({formatCount(u?.questionsToday ?? 0)} today), {formatCount(u?.tokensIn ?? 0)} tokens in and {formatCount(u?.tokensOut ?? 0)} out.</p>
        <DataTable label="Usage by person" rows={u?.byUser ?? []} getKey={(r) => r.name ?? ""} columns={columns} emptyTitle="No questions yet." />
      </Card>
    </div>
  );
}
