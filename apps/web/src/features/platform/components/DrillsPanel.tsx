"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { Reliability, ReliabilityDrill } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, DataList, Field, Input, formatDate, type DataColumn } from "@marunthagam/ui";
import { restoreDrillForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useRecordRestoreDrill } from "../reliabilityQueries";

/** The restore drills, each timed against the RTO of the tier it was run under; record a new one. A drill is due every few weeks (a setting); the Overview says when it is overdue. */
export function DrillsPanel({ data }: { data: Reliability }) {
  const [adding, setAdding] = useState(false);
  const minutes = (d: ReliabilityDrill) => Math.round((d.durationSeconds ?? 0) / 60);
  const result = (d: ReliabilityDrill) => (d.passed ? (d.withinRto ? <Badge tint="green">Within the RTO</Badge> : <Badge tint="red">Over the RTO</Badge>) : <Badge tint="red">Did not restore</Badge>);
  const columns: DataColumn<ReliabilityDrill>[] = [
    { id: "when", header: "Finished", track: "130px", cell: (d) => formatDate((d.finishedAt ?? "").slice(0, 10)) },
    { id: "took", header: "Took", track: "minmax(0,1fr)", cell: (d) => `${minutes(d)} min of ${d.rtoTargetMinutes} allowed` },
    { id: "result", header: "Result", track: "minmax(0,1fr)", cell: result },
    { id: "note", header: "Note", track: "minmax(0,1.6fr)", cell: (d) => <>{d.note}{d.by ? <span className="block text-[12.5px] text-ink-3">by {d.by}</span> : null}</> },
  ];
  return (
    <div className="flex flex-col gap-4" data-testid="rel-drills">
      {data.canManage && <div><Button onClick={() => setAdding(true)} data-testid="rel-drill-new">Record a drill</Button></div>}
      <DataList items={data.drills ?? []} getKey={(d) => d.id ?? ""} columns={columns} stacked={(d) => (<><span className="flex items-center gap-2 font-medium">{formatDate((d.finishedAt ?? "").slice(0, 10))}{result(d)}</span><span className="text-[12.5px] text-ink-3">{minutes(d)} min of {d.rtoTargetMinutes} allowed</span></>)} emptyTitle="No restore drill has been recorded." data-testid="rel-drill-list" />
      <FormSheet open={adding} title="Record a restore drill" onClose={() => setAdding(false)}><DrillForm onDone={() => setAdding(false)} /></FormSheet>
    </div>
  );
}

function DrillForm({ onDone }: { onDone: () => void }) {
  const record = useRecordRestoreDrill();
  const [id] = useState(() => crypto.randomUUID());
  const [started, setStarted] = useState("");
  const [finished, setFinished] = useState("");
  const [passed, setPassed] = useState(true);
  const [note, setNote] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const check = restoreDrillForm.safeParse({ startedAt: started, finishedAt: finished, note });
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    record.mutate({ id, startedAt: new Date(started).toISOString(), finishedAt: new Date(finished).toISOString(), passed, note: note.trim() || undefined }, { onSuccess: () => { toast.success("Drill recorded."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t record the drill. Try again.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="rel-drill-form">
      {error && <Callout tone="critical" data-testid="rel-error">{error}</Callout>}
      <Field label="Started" hint="Date and time, for example 2026-12-18T09:30." error={errors.startedAt}><Input value={started} onChange={(e) => setStarted(e.target.value)} data-testid="rel-drill-start" /></Field>
      <Field label="Finished" error={errors.finishedAt}><Input value={finished} onChange={(e) => setFinished(e.target.value)} data-testid="rel-drill-finish" /></Field>
      <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={passed} onChange={(e) => setPassed(e.target.checked)} data-testid="rel-drill-passed" />The data came back and was checked</label>
      <Field label="Note (optional)" error={errors.note}><Input value={note} onChange={(e) => setNote(e.target.value)} data-testid="rel-drill-note" /></Field>
      <div className="flex gap-2"><Button onClick={submit} loading={record.isPending} data-testid="rel-drill-save">Save</Button><Button variant="ghost" onClick={onDone}>Cancel</Button></div>
    </div>
  );
}
