"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { ChequeFormat } from "@marunthagam/api-client";
import { Badge, Button, Callout, Field, Input, Select, Skeleton } from "@marunthagam/ui";
import { chequeFormatForm, type ChequeFormatForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useChequeFormats, useChequeOptions, useSaveChequeFormat } from "../queries";

const MEASURES: [keyof ChequeFormatForm, string][] = [["widthMm", "Leaf width"], ["heightMm", "Leaf height"], ["dateX", "Date from left"], ["dateY", "Date from top"], ["payeeX", "Payee from left"], ["payeeY", "Payee from top"], ["wordsX", "Words from left"], ["wordsY", "Words from top"], ["amountX", "Figures from left"], ["amountY", "Figures from top"], ["crossingX", "Crossing from left"], ["crossingY", "Crossing from top"]];

/** The print layouts of cheque leaves (ACC-16): where each part sits on the bank's leaf, in mm. Banks print their leaves differently; make a test print on plain paper to tune one. */
export function ChequeFormatsTab({ canManage }: { canManage: boolean }) {
  const formats = useChequeFormats();
  const [editing, setEditing] = useState<ChequeFormat | "new" | null>(null);
  return (
    <div className="flex flex-col gap-3" data-testid="cheque-formats">
      {canManage && <div><Button onClick={() => setEditing("new")} data-testid="format-add">Add a format</Button></div>}
      {formats.isError ? <Callout tone="critical">{problemMessage(formats.error, "Couldn’t load the formats.")}</Callout> : formats.isPending ? <Skeleton className="h-24" /> : (
        <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
          {(formats.data ?? []).map((f) => (
            <li key={f.id} className="flex flex-wrap items-center gap-x-4 gap-y-1 px-4 py-2.5" data-testid="format-row">
              <span className="min-w-0 flex-1 basis-56 text-[13.5px] text-ink">{f.name}</span>
              <span className="text-[12.5px] tabular-nums text-ink-3">{f.widthMm} x {f.heightMm} mm · date {f.dateFormat}</span>
              {!f.active && <Badge tint="slate">Off</Badge>}
              {canManage && <Button size="sm" variant="outline" onClick={() => setEditing(f)} data-testid="format-edit">Change</Button>}
            </li>
          ))}
        </ul>
      )}
      <FormSheet open={editing !== null} title={editing === "new" ? "Add a leaf format" : "Change the leaf format"} onClose={() => setEditing(null)}>
        {editing && <FormatForm format={editing === "new" ? null : editing} onDone={() => setEditing(null)} />}
      </FormSheet>
    </div>
  );
}

function FormatForm({ format, onDone }: { format: ChequeFormat | null; onDone: () => void }) {
  const save = useSaveChequeFormat();
  const options = useChequeOptions();
  const [v, setV] = useState<Record<string, string>>({ name: format?.name ?? "", dateFormat: format?.dateFormat ?? "DDMMYYYY", ...Object.fromEntries(MEASURES.map(([k]) => [k, String((format as Record<string, unknown> | null)?.[k] ?? "")])) });
  const [active, setActive] = useState(format?.active ?? true);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const check = chequeFormatForm.safeParse(v);
    if (!check.success) return setErrors(Object.fromEntries(check.error.issues.map((i) => [String(i.path[0]), i.message])));
    setErrors({});
    setError(null);
    const body = { ...(check.data as Required<ChequeFormatForm>), active };
    save.mutate({ id: format?.id, version: format?.version, body }, { onSuccess: () => { toast.success("Format saved."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t save the format.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="format-form">
      {error && <Callout tone="critical" data-testid="format-error">{error}</Callout>}
      <Field label="Name" error={errors.name} required><Input value={v.name} onChange={(e) => setV({ ...v, name: e.target.value })} maxLength={80} data-testid="format-name" /></Field>
      <Field label="Date printed as" error={errors.dateFormat}><Select value={v.dateFormat ?? ""} onValueChange={(x) => setV({ ...v, dateFormat: x })} options={(options.data?.dateFormats ?? []).map((x) => ({ value: x, label: x }))} /></Field>
      <div className="grid grid-cols-2 gap-3">
        {MEASURES.map(([k, label]) => <Field key={k} label={`${label} (mm)`} error={errors[k]}><Input inputMode="decimal" value={v[k] ?? ""} onChange={(e) => setV({ ...v, [k]: e.target.value })} data-testid={`format-${k}`} /></Field>)}
      </div>
      <div className="flex justify-end gap-2">
        {format && <Button variant="outline" onClick={() => setActive(!active)}>{active ? "Switch off" : "Switch on (then save)"}</Button>}
        <Button onClick={submit} loading={save.isPending} data-testid="format-save">Save</Button>
      </div>
    </div>
  );
}
