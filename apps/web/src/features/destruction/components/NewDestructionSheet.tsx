"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { DestructionCandidate } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, Input, Select, Skeleton, formatDate, isoDateInZone } from "@marunthagam/ui";
import { destructionForm, destructionQty, witnessName } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useDestructionCandidates, useDestructionOptions, useRecordDestruction } from "../queries";

/** Records a destruction (CMP-14) against an approved write-off of expired or damaged stock: the batches and quantities (up to what is left), date, reason, method, place and witnesses. One Idempotency-Key per form. */
export function NewDestructionSheet({ open, onClose }: { open: boolean; onClose: () => void }) {
  return (
    <FormSheet open={open} title="Record a destruction" onClose={onClose}>
      {open && <RecordForm onDone={onClose} />}
    </FormSheet>
  );
}

type WitnessDraft = { name: string; designation: string };

function RecordForm({ onDone }: { onDone: () => void }) {
  const options = useDestructionOptions();
  const candidates = useDestructionCandidates("");
  const record = useRecordDestruction();
  const [adjustmentId, setAdjustment] = useState("");
  const [date, setDate] = useState(() => isoDateInZone("Asia/Kolkata"));
  const [reasonCode, setReason] = useState("");
  const [methodCode, setMethod] = useState("");
  const [location, setLocation] = useState("");
  const [agency, setAgency] = useState("");
  const [notes, setNotes] = useState("");
  const [qtys, setQtys] = useState<Record<string, string>>({});
  const [witnesses, setWitnesses] = useState<WitnessDraft[]>([{ name: "", designation: "" }, { name: "", designation: "" }]);
  const [error, setError] = useState<string | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [key] = useState(() => crypto.randomUUID());
  const all: DestructionCandidate[] = candidates.data ?? [];
  const chosen = all.find((c) => c.adjustmentId === adjustmentId);
  const min = options.data?.minWitnesses ?? 1;
  const max = options.data?.maxWitnesses ?? 6;
  const pick = (id: string) => {
    setAdjustment(id);
    setQtys({});
    const c = all.find((x) => x.adjustmentId === id);
    // The write-off's own reason is the likeliest reason for destroying it.
    if (c?.reasonCode === "EXPIRED") setReason("EXPIRED");
    else if (c?.reasonCode === "DAMAGE") setReason("DAMAGED");
  };
  const submit = () => {
    const found: Record<string, string> = {};
    const check = destructionForm.safeParse({ adjustmentId, destroyedOn: date, reasonCode, methodCode, location, agency, notes });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = i.message; });
    const lines = Object.entries(qtys).filter(([, v]) => v.trim() !== "").map(([adjustmentLineId, qty]) => ({ adjustmentLineId, qty: qty.trim() }));
    if (lines.length === 0) found.lines = "Enter the quantity destroyed for at least one batch.";
    else if (lines.some((l) => !destructionQty.safeParse(l.qty).success || Number(l.qty) <= 0)) found.lines = "Enter each quantity above zero, up to 3 decimals.";
    const named = witnesses.filter((w) => w.name.trim() !== "");
    if (named.length < min || named.some((w) => !witnessName.safeParse(w.name).success)) found.witnesses = `Name at least ${min} witnesses.`;
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    record.mutate({ key, body: { adjustmentId, destroyedOn: date, reasonCode, methodCode, location: location.trim(), agency: agency.trim() || undefined, notes: notes.trim() || undefined, lines, witnesses: named.map((w) => ({ name: w.name.trim(), designation: w.designation.trim() || undefined })) } },
      { onSuccess: () => { toast.success("Destruction recorded."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t record the destruction.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="destruction-form">
      {error && <Callout tone="critical" data-testid="destruction-error">{error}</Callout>}
      {candidates.isPending ? <Skeleton className="h-10" /> : all.length === 0 ? (
        <Callout tone="info" data-testid="destruction-none">No approved write-off of expired or damaged stock is waiting. Write the stock off under Inventory, Stock Adjustments, and get it approved first.</Callout>
      ) : (
        <Field label="Write-off" error={errors.adjustmentId} required>
          <Select value={adjustmentId} onValueChange={pick} options={all.map((c) => ({ value: c.adjustmentId ?? "", label: `${c.adjustmentNo} · ${c.reasonLabel} · ${c.branchName}` }))} placeholder="Choose the approved write-off" data-testid="destruction-adjustment" />
        </Field>
      )}
      {chosen && (
        <div className="flex flex-col gap-2" data-testid="destruction-batches">
          <span className="text-[12.5px] font-medium text-ink-2">Quantity destroyed, per batch</span>
          {(chosen.lines ?? []).map((l) => (
            <div key={l.lineId} className="grid grid-cols-[1fr_7rem] items-center gap-2" data-testid="destruction-batch">
              <span className="min-w-0 text-[13px] text-ink"><span className="block truncate">{l.itemName} · {l.batchNo}</span><span className="block text-[12px] text-ink-3">{l.expiry ? `Expires ${formatDate(l.expiry)} · ` : ""}{l.remaining} left of {l.writtenOff}</span></span>
              <Input inputMode="decimal" value={qtys[l.lineId ?? ""] ?? ""} onChange={(e) => setQtys((m) => ({ ...m, [l.lineId ?? ""]: e.target.value }))} aria-label={`Quantity of ${l.itemName} ${l.batchNo}`} placeholder={l.remaining} data-testid="destruction-qty" />
            </div>
          ))}
          {errors.lines && <p role="alert" className="text-[12.5px] text-critical">{errors.lines}</p>}
        </div>
      )}
      <div className="grid grid-cols-2 gap-3">
        <Field label="Destroyed on" error={errors.destroyedOn} required><DatePicker value={date} onChange={setDate} max={isoDateInZone("Asia/Kolkata")} /></Field>
        <Field label="Reason" error={errors.reasonCode} required><Select value={reasonCode} onValueChange={setReason} options={(options.data?.reasons ?? []).map((o) => ({ value: o.code ?? "", label: o.label ?? "" }))} placeholder="Choose" data-testid="destruction-reason" /></Field>
      </div>
      <Field label="Method" error={errors.methodCode} required><Select value={methodCode} onValueChange={setMethod} options={(options.data?.methods ?? []).map((o) => ({ value: o.code ?? "", label: o.label ?? "" }))} placeholder="Choose" data-testid="destruction-method" /></Field>
      <Field label="Place" error={errors.location} required><Input value={location} onChange={(e) => setLocation(e.target.value)} maxLength={200} data-testid="destruction-location" /></Field>
      <Field label="Agency" optional error={errors.agency}><Input value={agency} onChange={(e) => setAgency(e.target.value)} maxLength={120} /></Field>
      <div className="flex flex-col gap-2">
        <span className="text-[12.5px] font-medium text-ink-2">Witnesses (at least {min})</span>
        {witnesses.map((w, i) => (
          <div key={i} className="grid grid-cols-[1fr_1fr_auto] items-center gap-2" data-testid="destruction-witness">
            <Input value={w.name} onChange={(e) => setWitnesses((ws) => ws.map((x, k) => (k === i ? { ...x, name: e.target.value } : x)))} maxLength={100} placeholder="Name" aria-label={`Witness ${i + 1} name`} data-testid="destruction-witness-name" />
            <Input value={w.designation} onChange={(e) => setWitnesses((ws) => ws.map((x, k) => (k === i ? { ...x, designation: e.target.value } : x)))} maxLength={100} placeholder="Designation" aria-label={`Witness ${i + 1} designation`} />
            <Button size="sm" variant="ghost" disabled={witnesses.length <= min} onClick={() => setWitnesses((ws) => ws.filter((_, k) => k !== i))}>Remove</Button>
          </div>
        ))}
        {witnesses.length < max && <div><Button size="sm" variant="outline" onClick={() => setWitnesses((ws) => [...ws, { name: "", designation: "" }])}>Add a witness</Button></div>}
        {errors.witnesses && <p role="alert" className="text-[12.5px] text-critical">{errors.witnesses}</p>}
      </div>
      <Field label="Notes" optional error={errors.notes}><Input value={notes} onChange={(e) => setNotes(e.target.value)} maxLength={300} /></Field>
      <div className="flex justify-end"><Button onClick={submit} loading={record.isPending} disabled={all.length === 0} data-testid="destruction-save">Record destruction</Button></div>
    </div>
  );
}
