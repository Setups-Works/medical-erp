"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { CustomerTicketOptions } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Select, Textarea } from "@marunthagam/ui";
import { customerTicketForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useOpenTicket } from "../ticketQueries";
import { CustomerPick, type PickedCustomer } from "./CustomerPick";

/** A new ticket: a customer (or just a name), the issue, its category, priority and who takes it. */
export function NewTicketForm({ options, onDone }: { options: CustomerTicketOptions; onDone: (id?: string) => void }) {
  const open = useOpenTicket();
  const [id] = useState(() => crypto.randomUUID());
  const [customer, setCustomer] = useState<PickedCustomer | null>(null);
  const [name, setName] = useState("");
  const [billNo, setBillNo] = useState("");
  const [subject, setSubject] = useState("");
  const [description, setDescription] = useState("");
  const [category, setCategory] = useState("");
  const [priority, setPriority] = useState("");
  const [assignee, setAssignee] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const contact = customer?.name ?? name;
    const check = customerTicketForm.safeParse({ contact, subject, description, category, priority });
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    open.mutate({ id, partyId: customer?.id, contact: contact.trim(), billNo: billNo.trim() || undefined, subject: subject.trim(), description: description.trim(), category, priority, assigneeId: assignee || undefined }, {
      onSuccess: () => { toast.success("Ticket opened."); onDone(id); },
      onError: (e) => setError(problemMessage(e, "Couldn’t open the ticket. Try again.")),
    });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="ticket-form">
      {error && <Callout tone="critical" data-testid="ticket-error">{error}</Callout>}
      <CustomerPick picked={customer} onPick={setCustomer} />
      {!customer && <Field label="Or just a name" error={errors.contact}><Input value={name} onChange={(e) => setName(e.target.value)} data-testid="ticket-contact" /></Field>}
      <Field label="Subject" error={errors.subject}><Input value={subject} onChange={(e) => setSubject(e.target.value)} data-testid="ticket-subject" /></Field>
      <Field label="What happened" error={errors.description}><Textarea rows={4} value={description} onChange={(e) => setDescription(e.target.value)} data-testid="ticket-description" /></Field>
      <Field label="Category" error={errors.category}><Select value={category || undefined} onValueChange={setCategory} options={(options.categories ?? []).map((c) => ({ value: c.code ?? "", label: c.label ?? "" }))} placeholder="Choose a category" /></Field>
      <Field label="Priority" error={errors.priority}><Select value={priority || undefined} onValueChange={setPriority} options={(options.priorities ?? []).map((p) => ({ value: p.code ?? "", label: `${p.label} (${p.resolveHours} h)` }))} placeholder="Choose a priority" /></Field>
      <Field label="Assign to (optional)"><Select value={assignee || undefined} onValueChange={setAssignee} options={(options.assignees ?? []).map((a) => ({ value: a.id ?? "", label: a.name ?? "" }))} placeholder="No one yet" /></Field>
      <Field label="Bill number (optional)"><Input value={billNo} onChange={(e) => setBillNo(e.target.value)} data-testid="ticket-bill" /></Field>
      <div className="flex gap-2"><Button onClick={submit} loading={open.isPending} data-testid="ticket-save">Open ticket</Button><Button variant="ghost" onClick={() => onDone()}>Cancel</Button></div>
    </div>
  );
}
