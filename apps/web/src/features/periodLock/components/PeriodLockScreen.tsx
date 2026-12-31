"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { PeriodLock } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, DataList, DatePicker, Field, Input, ReportPage, Segmented, Select, Skeleton, formatDate, formatInstantInZone, type DataColumn } from "@marunthagam/ui";
import { lockRangeProblem, monthRange, periodLockForm, periodUnlockForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useLockPeriod, usePeriodLocks, useUnlockPeriod } from "../queries";

const ANY = "ALL";
const ZONE = "Asia/Kolkata";

/**
 * Period lock (/finance/period-lock, PLT-23): close a month or a date range of a company's books. While a range is locked nothing is posted into it, nothing is back-dated
 * into it and nothing dated in it is reversed; the refusal comes from the server wherever a voucher is written. Unlocking needs its own permission and a reason, and keeps the
 * lock as history; both are audited. Needs tenancy.periodlock.view; locking tenancy.periodlock.manage; unlocking tenancy.periodlock.unlock.
 */
export function PeriodLockScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("tenancy.periodlock.view");
  const canLock = permissions.has("tenancy.periodlock.manage");
  const canUnlock = permissions.has("tenancy.periodlock.unlock");
  const [status, setStatus] = useState("LOCKED");
  const [company, setCompany] = useState(ANY);
  const [locking, setLocking] = useState(false);
  const [unlocking, setUnlocking] = useState<PeriodLock | null>(null);
  const q = usePeriodLocks(company === ANY ? "" : company, status === ANY ? "" : status, canView);
  const d = q.data;
  const header = { eyebrow: "Finance", title: "Period lock", description: "Close a month or a date range: nothing is posted, back-dated or reversed into it." };
  if (!permissions.isPending && !canView) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the period locks. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const columns: DataColumn<PeriodLock>[] = [
    { id: "range", header: "Period", track: "minmax(0,1.3fr)", cell: (r) => <span className="font-medium text-ink">{formatDate(r.fromDate ?? "")} to {formatDate(r.toDate ?? "")}</span> },
    { id: "company", header: "Company", track: "minmax(0,1fr)", className: "truncate text-ink-2", cell: (r) => r.companyName },
    { id: "status", header: "Status", track: "110px", cell: (r) => <Badge tint={r.status === "LOCKED" ? "red" : "slate"}>{r.status === "LOCKED" ? "Locked" : "Unlocked"}</Badge> },
    { id: "note", header: "Note / reason", track: "minmax(0,1.4fr)", className: "truncate text-ink-2", cell: (r) => (r.status === "UNLOCKED" ? `Unlocked: ${r.unlockReason}` : (r.note ?? "")) },
    { id: "when", header: "Since", track: "minmax(0,1fr)", className: "text-ink-3", cell: (r) => formatInstantInZone(r.status === "UNLOCKED" ? (r.unlockedAt ?? "") : (r.lockedAt ?? ""), ZONE) },
    { id: "act", header: "", track: "110px", cell: (r) => (canUnlock && r.status === "LOCKED" ? <Button size="sm" variant="outline" onClick={() => setUnlocking(r)} data-testid="lock-unlock">Unlock</Button> : null) },
  ];
  return (
    <ReportPage {...header} actions={canLock ? <Button onClick={() => setLocking(true)} data-testid="lock-new">Lock a period</Button> : undefined}
      filters={
        <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
          <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={[{ value: "LOCKED", label: "Locked" }, { value: "UNLOCKED", label: "Unlocked (history)" }, { value: ANY, label: "All" }]} />
          {(d?.companies ?? []).length > 1 && <Select value={company} onValueChange={setCompany} options={[{ value: ANY, label: "All companies" }, ...(d?.companies ?? []).map((c) => ({ value: c.id ?? "", label: c.name ?? "" }))]} />}
        </div>
      }>
      <Card className="p-3.5 text-[13px] text-ink-2">While a period is locked the books refuse any sale, purchase, receipt, payment, return note or cash entry dated in it, and any reversal of one. Unlocking needs the unlock permission and a reason, and is recorded.</Card>
      {q.isError ? <Callout tone="critical">{problemMessage(q.error, "Couldn’t load the locks.")}</Callout> : q.isPending ? <Skeleton className="h-32" /> : (
        <DataList items={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} stacked={(r) => (<><span className="flex items-center gap-2"><span className="font-medium">{formatDate(r.fromDate ?? "")} to {formatDate(r.toDate ?? "")}</span><Badge tint={r.status === "LOCKED" ? "red" : "slate"}>{r.status === "LOCKED" ? "Locked" : "Unlocked"}</Badge></span><span className="text-[12.5px] text-ink-2">{r.companyName}</span><span className="text-[12.5px] text-ink-3">{columns.find((c) => c.id === "note")?.cell(r)}</span>{columns.find((c) => c.id === "act")?.cell(r)}</>)} loading={false} emptyTitle={status === "LOCKED" ? "No period is locked." : "Nothing to show."} data-testid="lock-list" />
      )}
      <FormSheet open={locking} title="Lock a period" onClose={() => setLocking(false)}>{locking && d && <LockForm today={d.today ?? ""} maxDays={d.maxDays ?? 0} companies={d.companies ?? []} onDone={() => setLocking(false)} />}</FormSheet>
      <FormSheet open={unlocking !== null} title="Unlock a period" onClose={() => setUnlocking(null)}>{unlocking && <UnlockForm lock={unlocking} onDone={() => setUnlocking(null)} />}</FormSheet>
    </ReportPage>
  );
}

function LockForm({ today, maxDays, companies, onDone }: { today: string; maxDays: number; companies: { id?: string; name?: string }[]; onDone: () => void }) {
  const lock = useLockPeriod();
  const [companyId, setCompany] = useState(companies.length === 1 ? (companies[0]?.id ?? "") : "");
  const [month, setMonth] = useState("");
  const [fromDate, setFrom] = useState("");
  const [toDate, setTo] = useState("");
  const [note, setNote] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  // Past months, newest first, as a shortcut for a whole month.
  const months = Array.from({ length: 12 }, (_, i) => { const t = new Date(`${today}T00:00:00Z`); t.setUTCMonth(t.getUTCMonth() - i - 1); return t.toISOString().slice(0, 7); });
  const pick = (m: string) => { setMonth(m); const r = monthRange(m); setFrom(r.from); setTo(r.to); };
  const submit = () => {
    const check = periodLockForm.safeParse({ companyId, fromDate, toDate, note });
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = i.message; });
    else { const p = lockRangeProblem(fromDate, toDate, today, maxDays); if (p) found.toDate = p; }
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    lock.mutate({ companyId, fromDate, toDate, note: note.trim() || undefined }, { onSuccess: () => { toast.success("Period locked."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t lock the period.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="lock-form">
      {error && <Callout tone="critical" data-testid="lock-error">{error}</Callout>}
      <Field label="Company" error={errors.companyId} required><Select value={companyId} onValueChange={setCompany} options={companies.map((c) => ({ value: c.id ?? "", label: c.name ?? "" }))} placeholder="Choose the company" data-testid="lock-company" /></Field>
      <Field label="A whole month" optional hint="Or choose the first and last day below."><Select value={month} onValueChange={pick} options={months.map((m) => ({ value: m, label: m }))} placeholder="Choose a month" data-testid="lock-month" /></Field>
      <div className="grid grid-cols-2 gap-3">
        <Field label="First day" error={errors.fromDate} required><DatePicker value={fromDate} onChange={(v) => { setFrom(v); setMonth(""); }} max={today} /></Field>
        <Field label="Last day" error={errors.toDate} required><DatePicker value={toDate} onChange={(v) => { setTo(v); setMonth(""); }} max={today} /></Field>
      </div>
      <Field label="Note" optional error={errors.note}><Input value={note} onChange={(e) => setNote(e.target.value)} maxLength={200} data-testid="lock-note" /></Field>
      <div className="flex justify-end"><Button onClick={submit} loading={lock.isPending} data-testid="lock-save">Lock period</Button></div>
    </div>
  );
}

function UnlockForm({ lock, onDone }: { lock: PeriodLock; onDone: () => void }) {
  const unlock = useUnlockPeriod();
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const check = periodUnlockForm.safeParse({ reason });
    if (!check.success) return setError(check.error.issues[0]?.message ?? "Say why.");
    setError(null);
    unlock.mutate({ id: lock.id ?? "", version: lock.version ?? 0, reason: reason.trim() }, { onSuccess: () => { toast.success("Period unlocked."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t unlock the period.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="unlock-form">
      {error && <Callout tone="critical" data-testid="unlock-error">{error}</Callout>}
      <p className="text-[13px] text-ink-2">{formatDate(lock.fromDate ?? "")} to {formatDate(lock.toDate ?? "")} will accept postings again. The unlock and your reason are recorded.</p>
      <Field label="Reason" required><Input value={reason} onChange={(e) => setReason(e.target.value)} maxLength={200} autoFocus data-testid="unlock-reason" /></Field>
      <div className="flex justify-end"><Button onClick={submit} loading={unlock.isPending} data-testid="unlock-save">Unlock period</Button></div>
    </div>
  );
}
