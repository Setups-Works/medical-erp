"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { CentralControl } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useSaveOutletPolicy } from "../queries";

/** The setting: which fields of each kind of data an outlet may change for itself. Nothing is allowed until chosen. */
export function PolicyPanel({ status }: { status: CentralControl }) {
  const save = useSaveOutletPolicy();
  const initial = Object.fromEntries((status.policy ?? []).flatMap((e) => (e.fields ?? []).map((f) => [`${e.entity}.${f.field}`, f.allowed ?? false])));
  const [allowed, setAllowed] = useState<Record<string, boolean>>(initial);
  const [error, setError] = useState<string | null>(null);
  const canManage = status.canManage ?? false;
  const submit = () => {
    setError(null);
    const changes = (status.policy ?? []).flatMap((e) => (e.fields ?? []).map((f) => ({ entity: e.entity ?? "", field: f.field ?? "", allowed: allowed[`${e.entity}.${f.field}`] ?? false })));
    save.mutate(changes, { onSuccess: () => toast.success("Override rules saved."), onError: (e) => setError(problemMessage(e, "Couldn’t save the rules. Try again.")) });
  };
  return (
    <div className="flex max-w-2xl flex-col gap-4" data-testid="cc-rules">
      {error && <Callout tone="critical" data-testid="cc-error">{error}</Callout>}
      <Callout tone="info">Everything is managed centrally unless you tick it here. Un-ticking a field also removes the overrides outlets already set on it.</Callout>
      {(status.policy ?? []).map((e) => (
        <Card key={e.entity} className="flex flex-col gap-2 p-4">
          <h2 className="text-[13px] font-medium text-ink">{e.label}</h2>
          {(e.fields ?? []).map((f) => (
            <label key={f.field} className="flex items-center gap-2 text-[13.5px] text-ink-2">
              <Checkbox checked={allowed[`${e.entity}.${f.field}`] ?? false} onChange={(ev) => setAllowed((cur) => ({ ...cur, [`${e.entity}.${f.field}`]: ev.target.checked }))} disabled={!canManage} data-testid={`cc-rule-${e.entity}-${f.field}`} />
              Outlets may change: {f.label}
            </label>
          ))}
        </Card>
      ))}
      {canManage && <div><Button onClick={submit} loading={save.isPending} data-testid="cc-rules-save">Save override rules</Button></div>}
    </div>
  );
}
