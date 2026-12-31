"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { SmsSettingView, SmsTemplateView } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Checkbox, Field, Input, PageHeader, Skeleton, formatDate } from "@marunthagam/ui";
import { smsSettingsForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useSaveSmsSettings, useSms } from "../queries";
import { SmsTemplateSheet } from "./SmsTemplateSheet";
import { SmsTestSheet } from "./SmsTestSheet";

/**
 * SMS integration (/admin/integrations/sms, NTF-04): Indian SMS goes through DLT, so the business records its sender header and principal entity id, registers each approved template (one live
 * template per purpose) and switches SMS on; a test send and the recent results with the last error show whether it works. Marunthagam's own SMS provider is deployment configuration: until it is
 * connected the page says nothing can be sent. Owner only (notification.sms.view / .manage); the API checks every call.
 */
export function SmsScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("notification.sms.view");
  const canManage = permissions.has("notification.sms.manage");
  const q = useSms(canView);
  const [editing, setEditing] = useState<SmsTemplateView | "new" | null>(null);
  const [testing, setTesting] = useState(false);
  const header = <PageHeader eyebrow="Administration" title="SMS integration" description="Send SMS through your DLT registration." className="mb-0" />;
  if (!permissions.isPending && !canView) {
    return <div className="flex flex-col gap-6">{header}<Callout tone="warning">You don&rsquo;t have permission to see the SMS settings. Ask the business owner if you need it.</Callout></div>;
  }
  const d = q.data;
  return (
    <div className="flex flex-col gap-6" data-testid="sms-integration">
      {header}
      {q.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void q.refetch()}>Try again</Button>}>{problemMessage(q.error, "Couldn’t load the SMS settings.")}</Callout>
      ) : !d ? <Skeleton className="h-64 w-full" /> : (
        <>
          {!d.transportAvailable && <Callout tone="warning" data-testid="sms-no-transport">Marunthagam has no SMS provider connected yet, so no message can be sent. You can still register your details and templates; they apply once the provider is connected.</Callout>}
          {d.setting?.lastStatus === "FAILED" && <Callout tone="critical" data-testid="sms-last-error">The last message did not go out{d.setting.lastSentAt ? ` (${formatDate(d.setting.lastSentAt.slice(0, 10))})` : ""}: {d.setting.lastError}</Callout>}
          <SettingsCard key={d.setting?.version} setting={d.setting ?? { enabled: false, version: 0 }} canManage={canManage} />
          <Card className="flex flex-col gap-3 p-4">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="text-[14px] font-medium text-ink">Registered templates</h2>
              {canManage && <div className="flex gap-2"><Button size="sm" variant="outline" disabled={(d.templates ?? []).length === 0} onClick={() => setTesting(true)} data-testid="sms-test-open">Send a test</Button><Button size="sm" onClick={() => setEditing("new")} data-testid="sms-template-new">Register a template</Button></div>}
            </div>
            {(d.templates ?? []).length === 0 ? <p className="text-[13px] text-ink-3" data-testid="sms-no-templates">No template yet. Register each message exactly as your DLT portal approved it.</p> : (
              <ul className="flex flex-col divide-y divide-line" data-testid="sms-templates">
                {(d.templates ?? []).map((t) => (
                  <li key={t.id} className="flex flex-wrap items-start gap-x-3 gap-y-1 py-2.5" data-testid="sms-template">
                    <div className="min-w-0 flex-1 basis-64">
                      <p className="text-[13.5px] font-medium text-ink">{t.name} <span className="font-normal text-ink-3">· {t.purposeLabel}</span></p>
                      <p className="text-[12.5px] text-ink-2">{t.body}</p>
                      <p className="font-mono text-[12px] text-ink-3">{t.dltTemplateId} · {t.categoryLabel} · {t.variables} {t.variables === 1 ? "variable" : "variables"}</p>
                    </div>
                    <Badge tint={t.active ? "green" : "slate"}>{t.active ? "Live" : "Off"}</Badge>
                    {canManage && <Button size="sm" variant="outline" onClick={() => setEditing(t)} data-testid="sms-template-edit">Change</Button>}
                  </li>
                ))}
              </ul>
            )}
          </Card>
          <Card className="flex flex-col gap-2 p-4">
            <h2 className="text-[14px] font-medium text-ink">Recent messages</h2>
            {(d.recent ?? []).length === 0 ? <p className="text-[13px] text-ink-3">Nothing sent yet.</p> : (
              <ul className="flex flex-col divide-y divide-line" data-testid="sms-recent">
                {(d.recent ?? []).map((r) => (
                  <li key={r.id} className="flex flex-wrap items-center gap-x-3 gap-y-0.5 py-2 text-[13px]">
                    <Badge tint={r.status === "SENT" ? "green" : "red"}>{r.status === "SENT" ? "Sent" : "Failed"}</Badge>
                    <span className="text-ink-2">{r.sentTo}</span><span className="text-ink-3">{r.purpose}</span>
                    {r.error && <span className="text-[12.5px] text-critical">{r.error}</span>}
                  </li>
                ))}
              </ul>
            )}
          </Card>
          <SmsTemplateSheet target={editing} purposes={d.purposes ?? []} categories={d.categories ?? []} bodyMax={d.bodyMax ?? 600} variableMax={d.variableMax ?? 30} onClose={() => setEditing(null)} />
          <SmsTestSheet open={testing} templates={(d.templates ?? []).filter((t) => t.active)} onClose={() => setTesting(false)} />
        </>
      )}
    </div>
  );
}

function SettingsCard({ setting, canManage }: { setting: SmsSettingView | { enabled: boolean; version: number }; canManage: boolean }) {
  const save = useSaveSmsSettings();
  const s = setting as SmsSettingView;
  const [enabled, setEnabled] = useState(Boolean(s.enabled));
  const [senderId, setSender] = useState(s.senderId ?? "");
  const [entityId, setEntity] = useState(s.entityId ?? "");
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const check = smsSettingsForm.safeParse({ enabled, senderId, entityId });
    if (!check.success) return setError(check.error.issues[0]?.message ?? "Check the details.");
    setError(null);
    save.mutate({ version: s.version ?? 0, enabled, senderId: senderId.trim() || undefined, entityId: entityId.trim() || undefined }, { onSuccess: () => toast.success("SMS settings saved."), onError: (e) => setError(problemMessage(e, "Couldn’t save the settings.")) });
  };
  return (
    <Card className="flex flex-col gap-4 p-4" data-testid="sms-settings">
      <h2 className="text-[14px] font-medium text-ink">DLT registration</h2>
      {error && <Callout tone="critical" data-testid="sms-error">{error}</Callout>}
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Sender header" hint="The 3 to 11 letters registered on DLT, e.g. MENOHQ."><Input value={senderId} onChange={(e) => setSender(e.target.value)} maxLength={11} disabled={!canManage} data-testid="sms-sender" /></Field>
        <Field label="Principal entity id" hint="10 to 25 digits, shown on your DLT portal."><Input inputMode="numeric" value={entityId} onChange={(e) => setEntity(e.target.value)} maxLength={25} disabled={!canManage} data-testid="sms-entity" /></Field>
      </div>
      <label className="flex items-start gap-3 text-[13.5px] text-ink">
        <Checkbox className="mt-0.5" checked={enabled} onChange={(e) => setEnabled(e.target.checked)} disabled={!canManage} data-testid="sms-enabled" aria-label="Send SMS" />
        <span>Send SMS for my business<span className="block text-[12.5px] text-ink-3">Needs the header, the entity id and at least one live template.</span></span>
      </label>
      {canManage && <div className="flex justify-end"><Button onClick={submit} loading={save.isPending} data-testid="sms-save">Save</Button></div>}
    </Card>
  );
}
