"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { Reliability, ReliabilitySetting } from "@marunthagam/api-client";
import { Badge, Button, Callout, Field, Input, Select } from "@marunthagam/ui";
import { reliabilitySettingForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useUpdateReliabilitySetting } from "../reliabilityQueries";

/** The tier, the database region and the recovery limits the checks hold the service to. A switch flips; a number or text is edited. */
export function ReliabilitySettingsPanel({ data }: { data: Reliability }) {
  const [error, setError] = useState<string | null>(null);
  return (
    <div className="flex max-w-2xl flex-col divide-y divide-hair rounded-card border border-hair" data-testid="rel-settings">
      {error && <Callout tone="critical" className="m-3" data-testid="rel-error">{error}</Callout>}
      {(data.settings ?? []).map((s) => <Row key={s.code} setting={s} tiers={data.tiers ?? []} canManage={data.canManage ?? false} onError={setError} />)}
    </div>
  );
}

function Row({ setting: s, tiers, canManage, onError }: { setting: ReliabilitySetting; tiers: NonNullable<Reliability["tiers"]>; canManage: boolean; onError: (m: string | null) => void }) {
  const update = useUpdateReliabilitySetting();
  const isFlag = s.unit === "on/off";
  const isTier = s.unit === "tier";
  const [editing, setEditing] = useState(false);
  const [text, setText] = useState(s.intValue != null ? String(s.intValue) : (s.textValue ?? ""));
  const [fieldError, setFieldError] = useState<string | null>(null);
  const code = s.code ?? "";
  const save = (body: { intValue?: number; textValue?: string }) => {
    onError(null);
    update.mutate({ code, version: s.version ?? 0, ...body }, { onSuccess: () => { setEditing(false); toast.success("Saved."); }, onError: (e) => onError(problemMessage(e, "Couldn’t save the setting. Try again.")) });
  };
  const submit = () => {
    const check = reliabilitySettingForm.safeParse({ value: text });
    if (!check.success) { setFieldError(check.error.issues[0]?.message ?? "Check the value."); return; }
    setFieldError(null);
    if (s.intValue != null) {
      if (!/^\d{1,4}$/.test(text.trim())) { setFieldError("Use a whole number."); return; }
      save({ intValue: Number(text.trim()) });
    } else save({ textValue: text.trim() });
  };
  const shown = isFlag ? <Badge tint={s.intValue === 1 ? "green" : "slate"}>{s.intValue === 1 ? "On" : "Off"}</Badge> : <span className="font-mono text-ink-2">{s.intValue != null ? `${s.intValue} ${s.unit}` : s.textValue || "Not set"}</span>;
  return (
    <div className="flex flex-col gap-2 px-4 py-3" data-testid={`rel-set-${code}`}>
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
        <p className="min-w-0 flex-1 basis-64 text-[13.5px] text-ink"><span className="font-medium">{s.label}</span> {shown}</p>
        {canManage && isFlag && <Button variant="outline" size="sm" loading={update.isPending} onClick={() => save({ intValue: s.intValue === 1 ? 0 : 1 })} data-testid={`rel-toggle-${code}`}>{s.intValue === 1 ? "Switch off" : "Switch on"}</Button>}
        {canManage && !isFlag && !editing && <Button variant="outline" size="sm" onClick={() => setEditing(true)} data-testid={`rel-edit-${code}`}>Change</Button>}
      </div>
      {editing && (
        <div className="flex max-w-xs flex-col gap-2">
          {isTier ? <Select aria-label={s.label} value={text || undefined} onValueChange={setText} options={tiers.map((t) => ({ value: t.code ?? "", label: t.label ?? "" }))} placeholder="Choose a tier" />
            : <Field label="Value" error={fieldError ?? undefined}><Input value={text} onChange={(e) => setText(e.target.value)} data-testid={`rel-input-${code}`} /></Field>}
          <div className="flex gap-2"><Button size="sm" onClick={submit} loading={update.isPending} data-testid={`rel-save-${code}`}>Save</Button><Button size="sm" variant="ghost" onClick={() => setEditing(false)}>Cancel</Button></div>
        </div>
      )}
    </div>
  );
}
