"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { HospitalPayer, HospitalPayers } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Checkbox, EmptyState, Field, Input, Select, Skeleton } from "@marunthagam/ui";
import { formErrors, hospitalPayerForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { usePayers, useSavePayer } from "../queries";

/** Insurers, TPAs and companies, with the share the patient pays (INT-13). */
export function PayersTab() {
  const payers = usePayers(true);
  const [editing, setEditing] = useState<HospitalPayer | "new" | null>(null);
  if (payers.isError) return <Callout tone="critical">{problemMessage(payers.error, "Couldn’t load payers.")}</Callout>;
  if (!payers.data) return <Skeleton className="h-32" />;
  const items = payers.data.items ?? [];
  return (
    <div className="flex flex-col gap-3">
      {payers.data.canManage && <div><Button onClick={() => setEditing("new")} data-testid="payer-new">Add payer</Button></div>}
      {editing && <PayerForm key={editing === "new" ? "new" : editing.id} payer={editing === "new" ? null : editing} types={payers.data.types ?? []} onDone={() => setEditing(null)} />}
      {items.length === 0 && <EmptyState title="No payers yet. Add the insurers, TPAs and companies that pay part of an IP bill." />}
      {items.map((p) => (
        <Card key={p.id} className="flex flex-wrap items-center justify-between gap-2 p-3 text-[13px] text-ink-2">
          <span><span className="font-medium text-ink">{p.name}</span> · {(payers.data.types ?? []).find((t) => t.code === p.type)?.label} · patient pays {p.copayPct}%</span>
          <span className="flex items-center gap-2">{!p.active && <Badge>Off</Badge>}{payers.data.canManage && <Button size="sm" variant="ghost" onClick={() => setEditing(p)}>Edit</Button>}</span>
        </Card>
      ))}
    </div>
  );
}

function PayerForm({ payer, types, onDone }: { payer: HospitalPayer | null; types: NonNullable<HospitalPayers["types"]>; onDone: () => void }) {
  const save = useSavePayer();
  const [v, setV] = useState({ name: payer?.name ?? "", type: payer?.type ?? "", copayPct: payer?.copayPct ?? "0", active: payer?.active ?? true });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const found = formErrors(hospitalPayerForm.safeParse(v));
    setErrors(found);
    setError(null);
    if (Object.keys(found).length > 0) return;
    save.mutate({ id: payer?.id, version: payer?.version, body: { name: v.name.trim(), type: v.type, copayPct: Number(v.copayPct), active: v.active } },
      { onSuccess: () => { toast.success("Saved."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t save.")) });
  };
  return (
    <Card className="grid gap-3 p-4 sm:grid-cols-2" data-testid="payer-form">
      {error && <div className="sm:col-span-2"><Callout tone="critical">{error}</Callout></div>}
      <Field label="Name" error={errors.name}><Input value={v.name} maxLength={120} onChange={(e) => setV({ ...v, name: e.target.value })} data-testid="payer-name" /></Field>
      <Field label="Kind" error={errors.type}><Select value={v.type || undefined} onValueChange={(type) => setV({ ...v, type })} options={types.map((t) => ({ value: t.code ?? "", label: t.label ?? "" }))} placeholder="Choose" aria-label="Kind" /></Field>
      <Field label="Patient pays (%)" error={errors.copayPct}><Input inputMode="decimal" value={v.copayPct} onChange={(e) => setV({ ...v, copayPct: e.target.value })} data-testid="payer-copay" /></Field>
      <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={v.active} onChange={(e) => setV({ ...v, active: e.target.checked })} />In use</label>
      <div className="flex gap-2 sm:col-span-2"><Button loading={save.isPending} onClick={submit} data-testid="payer-save">Save</Button><Button variant="ghost" onClick={onDone}>Cancel</Button></div>
    </Card>
  );
}
