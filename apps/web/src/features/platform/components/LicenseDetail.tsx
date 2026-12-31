"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { SoldLicenseDetail } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, DatePicker, Field, Input, Select, Skeleton, Textarea, formatDate, formatInstantInZone } from "@marunthagam/ui";
import { licenseReasonForm, type LicenseReasonValues } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useBusinesses } from "../businessQueries";
import { useLicense, useLicenseAction, type LicenseAction } from "../licenseQueries";
import { LicenseInvoices } from "./LicenseInvoices";
import { LicenseKeyNotice } from "./LicenseKeyNotice";

const ACTIONS = {
  extend: "Extend",
  "change-plan": "Change plan",
  suspend: "Suspend",
  resume: "Resume",
  "reissue-key": "Re-issue key",
  transfer: "Transfer",
  revoke: "Revoke",
} as const;
type Action = keyof typeof ACTIONS;
type PlanOption = { id?: string; name?: string };
const when = (iso: string) => formatInstantInZone(iso, "Asia/Kolkata");

function allowed(status: string | undefined): Action[] {
  if (status === "REVOKED") return [];
  const common: Action[] = ["extend", "change-plan", "reissue-key"];
  if (status === "ACTIVE") return [...common, "suspend", "transfer", "revoke"];
  if (status === "SUSPENDED") return [...common, "resume", "transfer", "revoke"];
  return [...common, "revoke"];
}

function TransferTarget({ value, onChange }: { value: string; onChange: (v: string) => void }) {
  const [q, setQ] = useState("");
  const found = useBusinesses(q, "", 0, true);
  return (
    <div className="flex flex-col gap-2">
      <Input aria-label="Search businesses" placeholder="Search by name or code" onChange={(e) => setQ(e.target.value)} />
      <Select value={value} onValueChange={onChange} options={(found.data?.items ?? []).map((b) => ({ value: b.id ?? "", label: `${b.name} (${b.code})` }))} data-testid="license-transfer-target" />
    </div>
  );
}

function ActionForm({ detail, action, plans, onDone, onKey }: { detail: SoldLicenseDetail; action: Action; plans: PlanOption[]; onDone: () => void; onKey: (k: string) => void }) {
  const l = detail.licence!;
  const run = useLicenseAction(l.id ?? "", l.version ?? 0);
  const [confirm, setConfirm] = useState<LicenseReasonValues | null>(null);
  const [error, setError] = useState<string | null>(null);
  const form = useForm<LicenseReasonValues>({ resolver: zodResolver(licenseReasonForm), defaultValues: { reason: "", expiresAt: "", planId: "", tenantId: "" } });

  const apply = async () => {
    if (!confirm) return;
    setError(null);
    const { reason, expiresAt, planId, tenantId } = confirm;
    const body: LicenseAction = action === "extend" ? { action, expiresAt, reason } : action === "change-plan" ? { action, planId, reason } : action === "transfer" ? { action, tenantId, reason } : { action, reason };
    try {
      const key = await run.mutateAsync(body);
      if (key) onKey(key);
      setConfirm(null);
      onDone();
    } catch (e) {
      setConfirm(null);
      setError(applyApiError(e, form.setError));
    }
  };

  return (
    <form onSubmit={form.handleSubmit((v) => setConfirm(v))} noValidate className="flex flex-col gap-3" data-testid="license-action-form">
      {error && <Callout tone="critical">{error}</Callout>}
      {action === "extend" && (
        <Field label="New end date" error={form.formState.errors.expiresAt?.message}>
          <Controller control={form.control} name="expiresAt" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={l.expiresAt} />} />
        </Field>
      )}
      {action === "change-plan" && (
        <Field label="New plan" error={form.formState.errors.planId?.message}>
          <Controller control={form.control} name="planId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={plans.map((p) => ({ value: p.id ?? "", label: p.name ?? "" }))} />} />
        </Field>
      )}
      {action === "transfer" && <Controller control={form.control} name="tenantId" render={({ field }) => <TransferTarget value={field.value} onChange={field.onChange} />} />}
      {form.formState.errors.tenantId && <p className="text-[12.5px] text-bad">{form.formState.errors.tenantId.message}</p>}
      <Field label="Reason" hint="Kept in the license history and the staff change log." error={form.formState.errors.reason?.message}>
        <Textarea rows={2} maxLength={300} data-testid="license-reason" {...form.register("reason")} />
      </Field>
      <div className="flex justify-end gap-2">
        <Button type="button" variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" variant={action === "revoke" ? "destructive" : "default"} data-testid="license-action-submit">
          {ACTIONS[action]}
        </Button>
      </div>
      <ConfirmDialog
        open={confirm !== null}
        onOpenChange={(o) => !o && setConfirm(null)}
        title={`${ACTIONS[action]}: ${l.buyerName}?`}
        description={action === "revoke" ? "A revoked license can't be brought back." : action === "reissue-key" ? "The old key stops working at once." : "This change is recorded with your name and reason."}
        confirmLabel={ACTIONS[action]}
        tone={action === "revoke" ? "destructive" : "default"}
        pending={run.isPending}
        onConfirm={() => void apply()}
      />
    </form>
  );
}

/** One license: what was sold, its history, activations and the changes staff may make. */
export function LicenseDetail({ id, plans, canManage }: { id: string; plans: PlanOption[]; canManage: boolean }) {
  const detail = useLicense(id);
  const [action, setAction] = useState<Action | null>(null);
  const [newKey, setNewKey] = useState<string | null>(null);
  if (detail.isError) return <Callout tone="critical">{problemMessage(detail.error, "Couldn't load the license.")}</Callout>;
  if (!detail.data?.licence) return <Skeleton className="h-48" />;
  const l = detail.data.licence;
  const facts: [string, string][] = [
    ["Plan", `${l.planName}${l.trial ? " (trial)" : ""}`],
    ["Status", l.status === "ISSUED" ? "Not activated" : l.status === "ACTIVE" ? "Active" : l.status === "SCHEDULED" ? "Waiting to start" : l.status === "SUSPENDED" ? "Suspended" : "Revoked"],
    ["Runs", `${formatDate(l.startsAt ?? "")} to ${formatDate(l.expiresAt ?? "")}`],
    ["Key ends in", l.keyLast4 ?? ""],
    ["Business", l.tenantName ?? "Not activated yet"],
    ["Email", l.buyerEmail ?? "—"],
    ["Mobile", l.buyerPhone ?? "—"],
    ["GSTIN", l.buyerGstin ?? "—"],
    ["Limits", `${l.maxUsers ?? "Unlimited"} users · ${l.maxBranches ?? "Unlimited"} branches · ${l.maxDevices ?? "Unlimited"} devices`],
    ["Notes", l.notes ?? "—"],
  ];

  return (
    <div className="flex flex-col gap-5" data-testid="license-detail">
      {newKey && <LicenseKeyNotice licenseKey={newKey} />}
      <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-[13px]">
        {facts.map(([label, value]) => (
          <div key={label} className="contents">
            <dt className="text-ink-3">{label}</dt>
            <dd className="break-words text-ink">{value}</dd>
          </div>
        ))}
      </dl>
      {canManage &&
        (action ? (
          <ActionForm key={action} detail={detail.data} action={action} plans={plans} onDone={() => setAction(null)} onKey={setNewKey} />
        ) : (
          <div className="flex flex-wrap gap-2">
            {allowed(l.status).map((a) => (
              <Button key={a} type="button" variant="outline" size="sm" onClick={() => setAction(a)}>
                {ACTIONS[a]}
              </Button>
            ))}
          </div>
        ))}
      <LicenseInvoices licence={l} canManage={canManage} />
      <section className="flex flex-col gap-2">
        <h3 className="text-[13.5px] font-medium text-ink">History</h3>
        <ul className="flex flex-col divide-y divide-line text-[12.5px]">
          {(detail.data.events ?? []).map((e) => (
            <li key={`${e.at}-${e.type}`} className="py-2">
              <span className="block text-ink">{e.summary}</span>
              <span className="block text-ink-3">{`${when(e.at ?? "")}${e.staffName ? ` · ${e.staffName}` : ""}${e.reason ? ` · ${e.reason}` : ""}`}</span>
            </li>
          ))}
        </ul>
      </section>
      <section className="flex flex-col gap-2">
        <h3 className="text-[13.5px] font-medium text-ink">Activations</h3>
        {(detail.data.activations ?? []).length === 0 ? (
          <p className="text-[12.5px] text-ink-3">Not activated yet.</p>
        ) : (
          <ul className="flex flex-col divide-y divide-line text-[12.5px]">
            {(detail.data.activations ?? []).map((a) => (
              <li key={a.at} className="py-2 text-ink">{`${when(a.at ?? "")} · ${a.tenantName ?? ""} · ${a.sourceIp ?? ""}`}</li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
