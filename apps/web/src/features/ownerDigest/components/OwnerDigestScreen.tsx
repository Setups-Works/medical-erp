"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { OwnerDigestRun, OwnerDigestSettings } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Checkbox, DataTable, Field, Input, Pagination, ReportPage, Select, Skeleton, formatDate, type TableColumn } from "@marunthagam/ui";
import { ownerDigestForm, splitDigestList } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { DIGEST_PAGE_SIZE, useDigestPreview, useDigestRuns, useDigestSettings, useSaveDigest, useSendDigest } from "../queries";

const RUN_TINT: Record<string, "green" | "red" | "amber"> = { SENT: "green", FAILED: "red", SKIPPED: "amber" };
const RUN_LABEL: Record<string, string> = { SENT: "Sent", FAILED: "Failed", SKIPPED: "Skipped" };

/**
 * Owner daily digest (/admin/notifications/digest, NTF-07): switch the end-of-day summary on, choose the hour (India time), the sections, and the email addresses and WhatsApp numbers it goes to; see today's digest as it
 * would be sent, send it now, and read the send log. Needs reporting.digest.view; changing and sending need .manage.
 */
export function OwnerDigestScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("reporting.digest.view");
  const settings = useDigestSettings(canView);
  const header = { eyebrow: "Administration", title: "Owner digest", description: "Your day in one message, every evening, by email and WhatsApp." };
  if (!permissions.isPending && !canView) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see the owner digest. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  return (
    <ReportPage {...header}>
      <div className="flex flex-col gap-4" data-testid="owner-digest">
        {settings.isError ? <Callout tone="critical">{problemMessage(settings.error, "Couldn’t load the digest.")}</Callout> : !settings.data ? <Skeleton className="h-48" /> : (
          <>
            <SettingsCard key={`${settings.data.version ?? "new"}`} s={settings.data} />
            <PreviewCard canSend={settings.data.canManage ?? false} saved={settings.data.saved ?? false} />
            <RunsCard />
          </>
        )}
      </div>
    </ReportPage>
  );
}

function SettingsCard({ s }: { s: OwnerDigestSettings }) {
  const save = useSaveDigest();
  const [enabled, setEnabled] = useState(s.enabled ?? false);
  const [hour, setHour] = useState(String(s.sendHour ?? 20));
  const [sections, setSections] = useState<string[]>(s.sections ?? []);
  const [viaEmail, setViaEmail] = useState(s.viaEmail ?? true);
  const [emailTo, setEmailTo] = useState((s.emailTo ?? []).join(", "));
  const [viaWhatsapp, setViaWhatsapp] = useState(s.viaWhatsapp ?? false);
  const [whatsappTo, setWhatsappTo] = useState((s.whatsappTo ?? []).join(", "));
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const canManage = s.canManage ?? false;
  const toggle = (code: string, on: boolean) => setSections((cur) => (on ? [...cur, code] : cur.filter((c) => c !== code)));
  const submit = () => {
    const found: Record<string, string> = {};
    const check = ownerDigestForm.safeParse({ enabled, sendHour: hour, sections, viaEmail, emailTo, viaWhatsapp, whatsappTo });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    save.mutate({ version: s.version ?? undefined, body: { enabled, sendHour: Number(hour), sections, viaEmail, emailTo: splitDigestList(emailTo.toLowerCase()), viaWhatsapp, whatsappTo: splitDigestList(whatsappTo) } }, {
      onSuccess: () => toast.success("Digest settings saved."),
      onError: (e) => setError(problemMessage(e, "Couldn’t save the settings. Try again.")),
    });
  };
  return (
    <Card className="flex flex-col gap-4 p-4" data-testid="digest-settings">
      {error && <Callout tone="critical" data-testid="digest-error">{error}</Callout>}
      {!s.emailReady && viaEmail && <Callout tone="warning" data-testid="digest-email-note">Email is not set up for this system, so the digest can&rsquo;t be emailed yet.</Callout>}
      {!s.whatsappReady && viaWhatsapp && <Callout tone="warning" data-testid="digest-whatsapp-note">WhatsApp is not switched on for this system, so the digest can&rsquo;t go by WhatsApp yet.</Callout>}
      <label className="flex items-center gap-2 text-[14px] font-medium text-ink">
        <Checkbox checked={enabled} onChange={(e) => setEnabled(e.target.checked)} disabled={!canManage} data-testid="digest-enabled" />
        Send the digest every evening
      </label>
      <Field label="Send from (India time)" error={errors.sendHour} hint="Sent once a day, from this hour." required>
        <Select value={hour} onValueChange={setHour} disabled={!canManage} options={Array.from({ length: 24 }, (_, h) => ({ value: String(h), label: `${String(h).padStart(2, "0")}:00` }))} data-testid="digest-hour" />
      </Field>
      <fieldset className="flex flex-col gap-2" disabled={!canManage}>
        <legend className="mb-1 text-[13px] font-medium text-ink">What it shows</legend>
        {errors.sections && <p role="alert" className="text-[12.5px] text-critical">{errors.sections}</p>}
        {(s.sectionOptions ?? []).map((o) => (
          <label key={o.code} className="flex items-center gap-2 text-[13.5px] text-ink-2">
            <Checkbox checked={sections.includes(o.code ?? "")} onChange={(e) => toggle(o.code ?? "", e.target.checked)} data-testid={`digest-section-${o.code}`} />
            {o.label}
          </label>
        ))}
      </fieldset>
      <div className="flex flex-col gap-2">
        <label className="flex items-center gap-2 text-[13.5px] text-ink"><Checkbox checked={viaEmail} onChange={(e) => setViaEmail(e.target.checked)} disabled={!canManage} data-testid="digest-via-email" />By email</label>
        <Field label="Email addresses" error={errors.emailTo} hint="Up to 5, separated by commas."><Input value={emailTo} onChange={(e) => setEmailTo(e.target.value)} disabled={!canManage} data-testid="digest-email-to" /></Field>
      </div>
      <div className="flex flex-col gap-2">
        <label className="flex items-center gap-2 text-[13.5px] text-ink"><Checkbox checked={viaWhatsapp} onChange={(e) => setViaWhatsapp(e.target.checked)} disabled={!canManage} data-testid="digest-via-whatsapp" />By WhatsApp</label>
        <Field label="WhatsApp numbers" error={errors.whatsappTo} hint="10-digit mobile numbers of people who agreed to get it, up to 5."><Input inputMode="numeric" value={whatsappTo} onChange={(e) => setWhatsappTo(e.target.value)} disabled={!canManage} data-testid="digest-whatsapp-to" /></Field>
      </div>
      {canManage && <div><Button onClick={submit} loading={save.isPending} data-testid="digest-save">Save</Button></div>}
    </Card>
  );
}

function PreviewCard({ canSend, saved }: { canSend: boolean; saved: boolean }) {
  const preview = useDigestPreview();
  const send = useSendDigest();
  const d = preview.data;
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="digest-preview">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-[13px] font-medium text-ink">Today&rsquo;s digest, as it would be sent</h2>
        {canSend && <Button variant="outline" size="sm" disabled={!saved} loading={send.isPending} onClick={() => send.mutate(undefined, { onSuccess: (r) => (r.failed ? toast.error(`${r.failed} could not be sent. See the log below.`) : toast.success(`Sent to ${r.sent} ${r.sent === 1 ? "recipient" : "recipients"}.`)), onError: (e) => toast.error(problemMessage(e, "Couldn’t send the digest.")) })} data-testid="digest-send">Send now</Button>}
      </div>
      {!saved && canSend && <p className="text-[12.5px] text-ink-3">Save the settings first to send it.</p>}
      {preview.isError ? <Callout tone="critical">{problemMessage(preview.error, "Couldn’t build the preview.")}</Callout> : !d ? <Skeleton className="h-24" /> : (
        <dl className="grid grid-cols-1 gap-x-6 gap-y-1 text-[13.5px] sm:grid-cols-2">
          {(d.lines ?? []).map((l) => (
            <div key={l.code} className="flex justify-between gap-3 border-b border-line py-1" data-testid={`digest-line-${l.code}`}>
              <dt className="text-ink-2">{l.label}</dt>
              <dd className="text-right tabular-nums text-ink">{l.available ? <>{l.value}{l.note && <span className="block text-[12px] text-ink-3">{l.note}</span>}</> : <span className="text-ink-3">not available: {l.note}</span>}</dd>
            </div>
          ))}
        </dl>
      )}
    </Card>
  );
}

function RunsCard() {
  const [page, setPage] = useState(0);
  const runs = useDigestRuns(page);
  const d = runs.data;
  const columns: TableColumn<OwnerDigestRun>[] = [
    { key: "at", header: "When", cell: (r) => `${formatDate((r.at ?? "").slice(0, 10))} ${(r.at ?? "").slice(11, 16)} UTC` },
    { key: "trigger", header: "How", cell: (r) => (r.trigger === "SCHEDULED" ? "Every evening" : "Send now") },
    { key: "channel", header: "Channel", cell: (r) => (r.channel === "EMAIL" ? "Email" : "WhatsApp") },
    { key: "to", header: "To", cell: (r) => <span className="font-mono text-[13px]">{r.to}</span> },
    { key: "status", header: "Result", cell: (r) => <><Badge tint={RUN_TINT[r.status ?? "SENT"]}>{RUN_LABEL[r.status ?? "SENT"]}</Badge>{r.message && <span className="block text-[12px] text-ink-3">{r.message}</span>}</> },
  ];
  return (
    <div className="flex flex-col gap-2" data-testid="digest-runs">
      <h2 className="text-[13px] font-medium text-ink">Send log</h2>
      {runs.isError ? <Callout tone="critical">{problemMessage(runs.error, "Couldn’t load the log.")}</Callout> : (
        <DataTable label="Digest send log" rows={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} loading={runs.isPending} emptyTitle="Nothing has been sent yet." data-testid="digest-run-table" />
      )}
      <Pagination page={page} size={DIGEST_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={runs.isFetching} noun="sends" />
    </div>
  );
}
