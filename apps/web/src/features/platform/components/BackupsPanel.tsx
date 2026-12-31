"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { Reliability, ReliabilityBackup } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, DataList, Field, Input, Select, formatDate, formatFileSize, type DataColumn } from "@marunthagam/ui";
import { backupCopyForm, recoveryWindowForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useRecordBackupCopy, useRecordRecoveryWindow } from "../reliabilityQueries";

/** The newest backups, each with its copies in other regions and whether each is encrypted, locked, protected and under separate credentials; record a copy; record the database's recovery window. */
export function BackupsPanel({ data }: { data: Reliability }) {
  const [adding, setAdding] = useState(false);
  const canManage = data.canManage ?? false;
  const yes = (v: boolean | undefined, on: string, off: string) => <Badge tint={v ? "green" : "red"}>{v ? on : off}</Badge>;
  const copies = (b: ReliabilityBackup) => ((b.copies ?? []).length === 0 ? <span className="text-ink-3">No copy recorded</span> : (
    <span className="flex flex-col gap-1">
      {(b.copies ?? []).map((c) => (
        <span key={c.id} className="flex flex-wrap items-center gap-1 text-[12.5px]">
          <strong className="text-ink">{c.region}</strong>{yes(c.encrypted, "Encrypted", "Not encrypted")}{c.immutableUntil ? <Badge tint="green">Locked until {formatDate(c.immutableUntil.slice(0, 10))}</Badge> : <Badge tint="red">Not locked</Badge>}{yes(c.deletionProtected, "Deletion protected", "Deletable")}{yes(c.separateCredentials, "Separate credentials", "Shared credentials")}
        </span>
      ))}
    </span>
  ));
  const when = (b: ReliabilityBackup) => <>{formatDate((b.finishedAt ?? "").slice(0, 10))} · {b.status === "SUCCEEDED" ? "Finished" : "Failed"}{b.sizeBytes ? ` · ${formatFileSize(b.sizeBytes)}` : ""}</>;
  const columns: DataColumn<ReliabilityBackup>[] = [
    { id: "when", header: "Backup", track: "minmax(0,1fr)", cell: when },
    { id: "copies", header: "Copies", track: "minmax(0,2.4fr)", cell: copies },
  ];
  return (
    <div className="flex flex-col gap-4" data-testid="rel-backups">
      <DataList items={data.backups ?? []} getKey={(b) => b.id ?? ""} columns={columns} stacked={(b) => (<><span className="font-medium">{when(b)}</span>{copies(b)}</>)} emptyTitle="No backup has been recorded yet." data-testid="rel-backup-list" />
      {canManage && <div className="flex flex-wrap gap-2"><Button onClick={() => setAdding(true)} data-testid="rel-copy-new">Record a copy</Button></div>}
      <WindowForm data={data} canManage={canManage} />
      <FormSheet open={adding} title="Record a backup copy" onClose={() => setAdding(false)}><CopyForm data={data} onDone={() => setAdding(false)} /></FormSheet>
    </div>
  );
}

function CopyForm({ data, onDone }: { data: Reliability; onDone: () => void }) {
  const record = useRecordBackupCopy();
  const [id] = useState(() => crypto.randomUUID());
  const [run, setRun] = useState("");
  const [region, setRegion] = useState("");
  const [encrypted, setEncrypted] = useState(true);
  const [keyRef, setKeyRef] = useState("");
  const [lockedUntil, setLockedUntil] = useState("");
  const [protectedOn, setProtectedOn] = useState(true);
  const [separate, setSeparate] = useState(true);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const check = backupCopyForm.safeParse({ backupRunId: run, region, encrypted, keyRef, lockedUntil, deletionProtected: protectedOn, separateCredentials: separate });
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    record.mutate({ id, backupRunId: run, region: region.trim(), encrypted, keyRef: keyRef.trim() || undefined, immutableUntil: lockedUntil ? new Date(`${lockedUntil}T00:00:00Z`).toISOString() : undefined, deletionProtected: protectedOn, separateCredentials: separate },
      { onSuccess: () => { toast.success("Copy recorded."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t record the copy. Try again.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="rel-copy-form">
      {error && <Callout tone="critical" data-testid="rel-error">{error}</Callout>}
      <Field label="Backup" error={errors.backupRunId}><Select value={run || undefined} onValueChange={setRun} options={(data.backups ?? []).map((b) => ({ value: b.id ?? "", label: `${formatDate((b.finishedAt ?? "").slice(0, 10))} · ${b.status === "SUCCEEDED" ? "Finished" : "Failed"}` }))} placeholder="Choose a backup" /></Field>
      <Field label="Region of the copy" hint="As the provider names it, for example southindia." error={errors.region}><Input value={region} onChange={(e) => setRegion(e.target.value)} data-testid="rel-copy-region" /></Field>
      <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={encrypted} onChange={(e) => setEncrypted(e.target.checked)} data-testid="rel-copy-encrypted" />Encrypted</label>
      <Field label="Name of the key" hint="The name only, never the key itself." error={errors.keyRef}><Input value={keyRef} onChange={(e) => setKeyRef(e.target.value)} data-testid="rel-copy-key" /></Field>
      <Field label="Locked (immutable) until" hint="Leave empty when the copy is not locked."><Input type="text" placeholder="yyyy-mm-dd" value={lockedUntil} onChange={(e) => setLockedUntil(e.target.value)} data-testid="rel-copy-lock" /></Field>
      <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={protectedOn} onChange={(e) => setProtectedOn(e.target.checked)} />Deletion protection is on</label>
      <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={separate} onChange={(e) => setSeparate(e.target.checked)} />Written with credentials that can&rsquo;t reach the live system</label>
      <div className="flex gap-2"><Button onClick={submit} loading={record.isPending} data-testid="rel-copy-save">Save</Button><Button variant="ghost" onClick={onDone}>Cancel</Button></div>
    </div>
  );
}

function WindowForm({ data, canManage }: { data: Reliability; canManage: boolean }) {
  const record = useRecordRecoveryWindow();
  const [earliest, setEarliest] = useState("");
  const [lag, setLag] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const p = data.pitr;
  const submit = () => {
    const check = recoveryWindowForm.safeParse({ earliestRestorePoint: earliest, archiveLagMinutes: lag });
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    record.mutate({ earliestRestorePoint: new Date(earliest).toISOString(), archiveLagMinutes: Number(lag) }, { onSuccess: () => toast.success("Recovery window recorded."), onError: (e) => setError(problemMessage(e, "Couldn’t record it. Try again.")) });
  };
  return (
    <div className="flex max-w-xl flex-col gap-3" data-testid="rel-window">
      <h2 className="text-[13px] font-medium text-ink">Point-in-time recovery</h2>
      <p className="text-[13px] text-ink-3">{p?.enabled ? `On, history kept for ${p.retentionDays} days.` : "Switched off."} {p?.reportedAt ? `Last reported ${formatDate(p.reportedAt.slice(0, 10))}: back to ${formatDate((p.earliestRestorePoint ?? "").slice(0, 10))}, ${p.archiveLagMinutes} minutes behind.` : "Nothing reported yet."}</p>
      {canManage && (
        <>
          {error && <Callout tone="critical" data-testid="rel-error">{error}</Callout>}
          <Field label="Earliest restore point" hint="Date and time as the database reports it, for example 2026-12-18T09:30." error={errors.earliestRestorePoint}><Input value={earliest} onChange={(e) => setEarliest(e.target.value)} data-testid="rel-pitr-earliest" /></Field>
          <Field label="Log archive is behind by (minutes)" error={errors.archiveLagMinutes}><Input inputMode="numeric" value={lag} onChange={(e) => setLag(e.target.value)} data-testid="rel-pitr-lag" /></Field>
          <div><Button variant="outline" onClick={submit} loading={record.isPending} data-testid="rel-pitr-save">Record the recovery window</Button></div>
        </>
      )}
    </div>
  );
}
