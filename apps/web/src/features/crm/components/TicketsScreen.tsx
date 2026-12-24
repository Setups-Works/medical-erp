"use client";

import { useState } from "react";
import type { CustomerTicket } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Input, PageHeader, Pagination, Select, formatCount, formatDate, type DataColumn, type Tint } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { TICKET_PAGE_SIZE, useTicketOptions, useTickets } from "../ticketQueries";
import { NewTicketForm } from "./NewTicketForm";
import { TicketDetailPanel } from "./TicketDetailPanel";

export const TICKET_STATUS: Record<string, { label: string; tint: Tint }> = {
  OPEN: { label: "Open", tint: "amber" }, IN_PROGRESS: { label: "In progress", tint: "blue" }, WAITING: { label: "Waiting", tint: "violet" }, RESOLVED: { label: "Resolved", tint: "green" }, CLOSED: { label: "Closed", tint: "slate" },
};

/** Support tickets (/crm/tickets; CRM-07): customer issues beyond complaints, the most urgent first. Needs crm.ticket.view; opening and changing need crm.ticket.manage. */
export function TicketsScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("crm.ticket.view");
  const canManage = permissions.has("crm.ticket.manage");
  const [status, setStatus] = useState("ACTIVE");
  const [priority, setPriority] = useState("");
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(0);
  const q = useDebouncedValue(search).trim();
  const options = useTicketOptions(canView);
  const list = useTickets({ status, priority, q }, page, canView);
  const [creating, setCreating] = useState(false);
  const [open, setOpen] = useState("");
  const header = <PageHeader eyebrow="CRM" title="Support tickets" description="Customer issues beyond complaints: who has each one, how urgent it is and when it is due." />;
  if (!permissions.isPending && !canView) return <div className="flex flex-col gap-4">{header}<Callout tone="warning">You don&rsquo;t have permission to see tickets. Ask the business owner if you need it.</Callout></div>;
  const badge = (t: CustomerTicket) => <span className="flex flex-wrap gap-1"><Badge tint={TICKET_STATUS[t.status ?? "OPEN"]?.tint ?? "slate"}>{TICKET_STATUS[t.status ?? "OPEN"]?.label}</Badge>{t.overdue && <Badge tint="red">Overdue</Badge>}</span>;
  const what = (t: CustomerTicket) => <><span className="block text-ink">#{t.number} · {t.subject}</span><span className="block text-[12.5px] text-ink-3">{t.contact} · {t.categoryLabel}{t.billNo ? ` · bill ${t.billNo}` : ""}</span></>;
  const view = (t: CustomerTicket) => <Button size="sm" variant="ghost" onClick={() => setOpen(t.id ?? "")} data-testid={`ticket-open-${t.number}`}>Open</Button>;
  const columns: DataColumn<CustomerTicket>[] = [
    { id: "what", header: "Ticket", track: "minmax(0,2fr)", cell: what },
    { id: "priority", header: "Priority", track: "100px", cell: (t) => t.priorityLabel },
    { id: "owner", header: "Assigned to", track: "minmax(0,1fr)", cell: (t) => t.assigneeName ?? <span className="text-ink-3">No one</span> },
    { id: "due", header: "Due", track: "110px", cell: (t) => (t.dueAt ? formatDate(t.dueAt.slice(0, 10)) : "") },
    { id: "status", header: "Status", track: "minmax(0,1fr)", cell: badge },
    { id: "act", header: "", track: "80px", cell: view },
  ];
  return (
    <div className="flex flex-col gap-4">
      {header}
      {list.isError && <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the tickets.")}</Callout>}
      {list.data && <p className="text-[13px] text-ink-2" data-testid="ticket-summary">{formatCount(list.data.open ?? 0)} open, {formatCount(list.data.overdue ?? 0)} overdue.</p>}
      <div className="flex flex-wrap items-center gap-2">
        <Input aria-label="Search by number, subject or name" placeholder="Search number, subject, name" value={search} onChange={(e) => { setSearch(e.target.value); setPage(0); }} className="w-56" />
        <Select aria-label="Filter by status" value={status || "all"} onValueChange={(v) => { setStatus(v === "all" ? "" : v); setPage(0); }} options={[{ value: "ACTIVE", label: "Not resolved" }, { value: "all", label: "Every status" }, ...Object.entries(TICKET_STATUS).map(([value, s]) => ({ value, label: s.label }))]} className="w-44" />
        <Select aria-label="Filter by priority" value={priority || "all"} onValueChange={(v) => { setPriority(v === "all" ? "" : v); setPage(0); }} options={[{ value: "all", label: "Every priority" }, ...(options.data?.priorities ?? []).map((p) => ({ value: p.code ?? "", label: p.label ?? "" }))]} className="w-44" />
        {canManage && <Button onClick={() => setCreating(true)} data-testid="ticket-new">New ticket</Button>}
      </div>
      <DataList items={list.data?.items ?? []} getKey={(t) => t.id ?? ""} columns={columns} loading={list.isPending}
        stacked={(t) => (<>{badge(t)}{what(t)}<span className="text-[12.5px] text-ink-3">{t.priorityLabel} · {t.assigneeName ?? "no one"} · due {t.dueAt ? formatDate(t.dueAt.slice(0, 10)) : ""}</span><span>{view(t)}</span></>)}
        emptyTitle="No tickets here." data-testid="ticket-list" />
      <Pagination page={page} size={TICKET_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="tickets" />
      <FormSheet open={creating} title="New ticket" onClose={() => setCreating(false)}>{options.data && <NewTicketForm options={options.data} onDone={(id) => { setCreating(false); if (id) setOpen(id); }} />}</FormSheet>
      <FormSheet open={open !== ""} title="Ticket" onClose={() => setOpen("")}>{open && options.data && <TicketDetailPanel id={open} options={options.data} canManage={canManage} />}</FormSheet>
    </div>
  );
}
