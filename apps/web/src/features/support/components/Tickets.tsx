"use client";

import { useState } from "react";
import type { SupportTicket } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Field, Skeleton, Textarea, formatInstantInZone } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useEscalate, useRate, useReply, useThread, useTickets } from "../queries";

const ZONE = "Asia/Kolkata";
const STATUS: Record<string, string> = { OPEN: "Open", WAITING: "Waiting for you", RESOLVED: "Resolved" };

/** The ticket list with one ticket open below; {@code staff} is Marunthagam's side of the same conversation. */
export function Tickets({ staff }: { staff: boolean }) {
  const tickets = useTickets(staff);
  const [open, setOpen] = useState("");
  const items = tickets.data?.items ?? [];
  return (
    <section className="flex flex-col gap-2">
      {tickets.isError && <Callout tone="critical">{problemMessage(tickets.error, "Couldn't load the tickets.")}</Callout>}
      {tickets.isPending && <Skeleton className="h-16" />}
      {tickets.data && items.length === 0 && <p className="text-[12.5px] text-ink-3">No tickets yet.</p>}
      {items.map((t) => (
        <Card key={t.id} className="flex flex-col gap-2 p-4" data-testid="ticket-row">
          <Button type="button" variant="ghost" className="flex h-auto flex-wrap items-center justify-start gap-2 px-0 text-left" aria-expanded={open === t.id} onClick={() => setOpen(open === t.id ? "" : (t.id ?? ""))}>
            <span className="min-w-0 flex-1 basis-48 text-[13.5px] text-ink">{`#${t.number} ${t.subject}${staff ? ` · ${t.businessName}` : ""}`}</span>
            <Badge>{staff && t.status === "WAITING" ? "Waiting for the business" : (STATUS[t.status ?? ""] ?? t.status)}</Badge>
            {t.overdue && <Badge tint="red">{t.escalated ? "Escalated" : "Overdue"}</Badge>}
          </Button>
          {open === t.id && <Thread staff={staff} ticket={t} />}
        </Card>
      ))}
    </section>
  );
}

function Thread({ staff, ticket }: { staff: boolean; ticket: SupportTicket }) {
  const id = ticket.id ?? "";
  const thread = useThread(staff, id);
  const reply = useReply(staff, id);
  const escalate = useEscalate(id);
  const rate = useRate(id);
  const [body, setBody] = useState("");
  const send = (resolve: boolean) => reply.mutate({ body, resolve }, { onSuccess: () => setBody("") });
  const failed = reply.error ?? escalate.error ?? rate.error;
  return (
    <div className="flex flex-col gap-2 border-t border-line pt-2">
      <p className="text-[12.5px] text-ink-3">{`${ticket.priority} · reply by ${formatInstantInZone(ticket.respondBy, ZONE)} · fix by ${formatInstantInZone(ticket.resolveBy, ZONE)}`}</p>
      {thread.isPending && <Skeleton className="h-10" />}
      {(thread.data?.messages ?? []).map((m, i) => (
        <div key={i} className="flex flex-col">
          <span className="text-[12.5px] text-ink-3">{`${m.authorName} · ${formatInstantInZone(m.createdAt, ZONE)}`}</span>
          <p className="whitespace-pre-wrap text-[13px] text-ink">{m.body}</p>
        </div>
      ))}
      {failed ? <Callout tone="critical">{problemMessage(failed, "Couldn't update the ticket.")}</Callout> : null}
      <Field label="Message">
        <Textarea rows={3} maxLength={4000} value={body} onChange={(e) => setBody(e.target.value)} />
      </Field>
      <div className="flex flex-wrap gap-2">
        <Button size="sm" loading={reply.isPending} disabled={!body.trim()} onClick={() => send(false)}>
          Send reply
        </Button>
        {staff && (
          <Button size="sm" variant="outline" disabled={!body.trim()} onClick={() => send(true)}>
            Reply and resolve
          </Button>
        )}
        {!staff && ticket.overdue && !ticket.escalated && (
          <Button size="sm" variant="outline" loading={escalate.isPending} onClick={() => escalate.mutate(undefined)}>
            Escalate
          </Button>
        )}
      </div>
      {!staff && ticket.status === "RESOLVED" && (
        <div className="flex flex-wrap items-center gap-2" role="group" aria-label="Rate the help">
          <span className="text-[12.5px] text-ink-3">{ticket.rating ? `You rated this ${ticket.rating} of 5.` : "How was the help? (5 is best)"}</span>
          {[1, 2, 3, 4, 5].map((n) => (
            <Button key={n} size="sm" variant={ticket.rating === n ? "default" : "outline"} onClick={() => rate.mutate({ rating: n })}>
              {n}
            </Button>
          ))}
        </div>
      )}
    </div>
  );
}
