"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { CustomerTicket, CustomerTicketDetail, CustomerTicketOptions } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Select, Skeleton, Textarea, formatDate } from "@marunthagam/ui";
import { customerTicketChangeForm, customerTicketNoteForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useAddTicketNote, useChangeTicket, useTicket } from "../ticketQueries";

const NONE = "none";

/** One ticket: change it (assign, set status, resolve, close, reopen) and read its history of notes and changes. */
export function TicketDetailPanel({ id, options, canManage }: { id: string; options: CustomerTicketOptions; canManage: boolean }) {
  const query = useTicket(id);
  if (query.isError) return <Callout tone="critical">{problemMessage(query.error, "Couldn’t load the ticket.")}</Callout>;
  if (!query.data?.ticket) return <Skeleton className="h-64" />;
  return <Loaded key={query.data.ticket.version} data={query.data} ticket={query.data.ticket} options={options} canManage={canManage} />;
}

function Loaded({ data, ticket: t, options, canManage }: { data: CustomerTicketDetail; ticket: CustomerTicket; options: CustomerTicketOptions; canManage: boolean }) {
  const change = useChangeTicket();
  const add = useAddTicketNote();
  const [subject, setSubject] = useState(t.subject ?? "");
  const [description, setDescription] = useState(t.description ?? "");
  const [category, setCategory] = useState(t.category ?? "");
  const [priority, setPriority] = useState(t.priority ?? "");
  const [status, setStatus] = useState(t.status ?? "OPEN");
  const [assignee, setAssignee] = useState(t.assigneeId ?? NONE);
  const [resolution, setResolution] = useState(t.resolution ?? "");
  const [note, setNote] = useState("");
  const [noteId, setNoteId] = useState(() => crypto.randomUUID());
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const save = () => {
    const check = customerTicketChangeForm.safeParse({ subject, description, category, priority, status, resolution });
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    change.mutate({ id: t.id ?? "", version: t.version ?? 0, body: { subject: subject.trim(), description: description.trim(), category, priority, status, assigneeId: assignee === NONE ? undefined : assignee, resolution: resolution.trim() || undefined } },
      { onSuccess: () => toast.success("Saved."), onError: (e) => setError(problemMessage(e, "Couldn’t save the ticket. Try again.")) });
  };
  const addNote = () => {
    const check = customerTicketNoteForm.safeParse({ body: note });
    if (!check.success) { setErrors({ note: check.error.issues[0]?.message ?? "Write the note." }); return; }
    setErrors({});
    add.mutate({ ticketId: t.id ?? "", id: noteId, body: note.trim() }, { onSuccess: () => { setNote(""); setNoteId(crypto.randomUUID()); }, onError: (e) => setError(problemMessage(e, "Couldn’t add the note.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="ticket-detail">
      <p className="text-[13px] text-ink-3">#{t.number} · {t.contact}{t.billNo ? ` · bill ${t.billNo}` : ""} · opened {formatDate((t.createdAt ?? "").slice(0, 10))}{t.createdBy ? ` by ${t.createdBy}` : ""} · due {formatDate((t.dueAt ?? "").slice(0, 10))}</p>
      {error && <Callout tone="critical" data-testid="ticket-error">{error}</Callout>}
      <Field label="Subject" error={errors.subject}><Input value={subject} onChange={(e) => setSubject(e.target.value)} disabled={!canManage} /></Field>
      <Field label="What happened" error={errors.description}><Textarea rows={3} value={description} onChange={(e) => setDescription(e.target.value)} disabled={!canManage} /></Field>
      <Field label="Status"><Select value={status} onValueChange={setStatus} disabled={!canManage} options={[["OPEN", "Open"], ["IN_PROGRESS", "In progress"], ["WAITING", "Waiting"], ["RESOLVED", "Resolved"], ["CLOSED", "Closed"]].map(([value, label]) => ({ value: value as string, label: label as string }))} /></Field>
      <Field label="Priority"><Select value={priority} onValueChange={setPriority} disabled={!canManage} options={(options.priorities ?? []).map((p) => ({ value: p.code ?? "", label: p.label ?? "" }))} /></Field>
      <Field label="Category"><Select value={category} onValueChange={setCategory} disabled={!canManage} options={(options.categories ?? []).map((c) => ({ value: c.code ?? "", label: c.label ?? "" }))} /></Field>
      <Field label="Assigned to"><Select value={assignee} onValueChange={setAssignee} disabled={!canManage} options={[{ value: NONE, label: "No one" }, ...(options.assignees ?? []).map((a) => ({ value: a.id ?? "", label: a.name ?? "" }))]} /></Field>
      <Field label="Resolution" error={errors.resolution}><Textarea rows={2} value={resolution} onChange={(e) => setResolution(e.target.value)} disabled={!canManage} data-testid="ticket-resolution" /></Field>
      {canManage && <div><Button onClick={save} loading={change.isPending} data-testid="ticket-update">Save ticket</Button></div>}
      <h2 className="text-[13px] font-medium text-ink">History</h2>
      <ul className="flex flex-col gap-2 text-[13px] text-ink-2" data-testid="ticket-history">
        {(data.notes ?? []).length === 0 && <li className="text-ink-3">Nothing yet.</li>}
        {(data.notes ?? []).map((n) => (
          <li key={n.id}><span className="text-ink-3">{formatDate((n.at ?? "").slice(0, 10))}{n.by ? ` · ${n.by}` : ""}{n.kind === "CHANGE" ? " · change" : ""}</span><br />{n.body}</li>
        ))}
      </ul>
      {canManage && (
        <>
          <Field label="Add a note" error={errors.note}><Textarea rows={2} value={note} onChange={(e) => setNote(e.target.value)} data-testid="ticket-note" /></Field>
          <div><Button variant="outline" onClick={addNote} loading={add.isPending} data-testid="ticket-note-add">Add note</Button></div>
        </>
      )}
    </div>
  );
}
