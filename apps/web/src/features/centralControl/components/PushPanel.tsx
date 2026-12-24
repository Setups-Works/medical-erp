"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { CentralControl, CentralEntity } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, DataList, Field, Input, formatCount, formatDate, type DataColumn } from "@marunthagam/ui";
import { centralPushForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { usePushCentral } from "../queries";

/** What head office manages, whether it changed since the last push, and the push itself: to every outlet or to the ones ticked. */
export function PushPanel({ status }: { status: CentralControl }) {
  const push = usePushCentral();
  const outlets = (status.outlets ?? []).filter((o) => !o.headOffice);
  const [chosen, setChosen] = useState<string[]>([]);
  const [note, setNote] = useState("");
  const [error, setError] = useState<string | null>(null);
  const canManage = status.canManage ?? false;
  const run = (entity: string) => {
    const check = centralPushForm.safeParse({ note });
    if (!check.success) { setError(check.error.issues[0]?.message ?? "Check the note."); return; }
    setError(null);
    push.mutate({ id: crypto.randomUUID(), entity, branchIds: chosen.length ? chosen : undefined, note: note.trim() || undefined }, {
      onSuccess: () => toast.success("Pushed."),
      onError: (e) => setError(problemMessage(e, "Couldn’t push. Try again.")),
    });
  };
  const state = (e: CentralEntity) => (e.lastPush ? (e.changedSincePush ? <Badge tint="amber">Changed</Badge> : <Badge tint="green">Up to date</Badge>) : <Badge tint="slate">Never pushed</Badge>);
  const lastText = (e: CentralEntity) => (e.lastPush ? `${formatDate((e.lastPush.at ?? "").slice(0, 10))}${e.lastPush.pendingOutlets ? ` · ${e.lastPush.pendingOutlets} waiting` : ""}` : "");
  const button = (e: CentralEntity) => (canManage ? <Button size="sm" variant="outline" loading={push.isPending} disabled={outlets.length === 0} onClick={() => run(e.code ?? "")} data-testid={`cc-push-${e.code}`}>Push</Button> : null);
  const columns: DataColumn<CentralEntity>[] = [
    { id: "label", header: "What", track: "minmax(0,2fr)", cell: (e) => <><span className="block font-medium text-ink">{e.label}</span><span className="block text-[12.5px] text-ink-3">{e.description}</span></> },
    { id: "records", header: "Records", track: "90px", cell: (e) => formatCount(e.records ?? 0) },
    { id: "state", header: "Since the last push", track: "150px", cell: state },
    { id: "last", header: "Last push", track: "minmax(0,1fr)", cell: lastText },
    { id: "act", header: "", track: "90px", cell: button },
  ];
  return (
    <div className="flex flex-col gap-4" data-testid="cc-push">
      {error && <Callout tone="critical" data-testid="cc-error">{error}</Callout>}
      {outlets.length === 0 && <Callout tone="info">There is no outlet besides head office yet. Add a branch under Branches to push to it.</Callout>}
      {canManage && outlets.length > 0 && (
        <fieldset className="flex flex-col gap-2">
          <legend className="mb-1 text-[13px] text-ink-2">Push to (none ticked = every outlet)</legend>
          <div className="flex flex-wrap gap-x-4 gap-y-2">
            {outlets.map((o) => (
              <label key={o.id} className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={chosen.includes(o.id ?? "")} onChange={(e) => setChosen((cur) => (e.target.checked ? [...cur, o.id ?? ""] : cur.filter((c) => c !== o.id)))} data-testid={`cc-outlet-${o.code}`} />{o.name}</label>
            ))}
          </div>
          <Field label="Note (optional)"><Input value={note} onChange={(e) => setNote(e.target.value)} data-testid="cc-note" /></Field>
        </fieldset>
      )}
      <DataList items={status.entities ?? []} getKey={(e) => e.code ?? ""} columns={columns}
        stacked={(e) => (<><span className="flex items-center gap-2"><span className="font-medium">{e.label}</span>{state(e)}</span><span className="text-[12.5px] text-ink-3">{formatCount(e.records ?? 0)} records · {lastText(e) || "never pushed"}</span><span>{button(e)}</span></>)}
        emptyTitle="Nothing to push." data-testid="cc-entities" />
    </div>
  );
}
