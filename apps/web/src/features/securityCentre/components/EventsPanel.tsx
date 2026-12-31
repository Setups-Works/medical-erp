"use client";

import { useState } from "react";
import type { SecurityEvent } from "@marunthagam/api-client";
import { Badge, Callout, DataTable, Pagination, formatDate, type TableColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { SECURITY_PAGE_SIZE, useSecurityEvents } from "../queries";
import { EVENT_LABEL, EVENT_TINT } from "../utils";

/** The risky-event log: new devices and networks, passkey checks, passkeys added or removed, sessions signed out. */
export function EventsPanel() {
  const [page, setPage] = useState(0);
  const events = useSecurityEvents(page);
  const d = events.data;
  const columns: TableColumn<SecurityEvent>[] = [
    { key: "at", header: "When", cell: (e) => `${formatDate((e.at ?? "").slice(0, 10))} ${(e.at ?? "").slice(11, 16)} UTC` },
    { key: "kind", header: "What", cell: (e) => <Badge tint={EVENT_TINT[e.kind ?? ""] ?? "slate"}>{EVENT_LABEL[e.kind ?? ""] ?? e.kind}</Badge> },
    { key: "who", header: "Person", cell: (e) => e.userName },
    { key: "detail", header: "Detail", cell: (e) => <span className="break-all text-[12.5px] text-ink-2">{[e.device, e.network, e.detail].filter(Boolean).join(" · ")}</span> },
  ];
  return (
    <div className="flex flex-col gap-2" data-testid="security-events">
      <h2 className="text-[13px] font-medium text-ink">Recent risky events</h2>
      {events.isError ? <Callout tone="critical">{problemMessage(events.error, "Couldn’t load the events.")}</Callout> : <DataTable label="Risky events" rows={d?.items ?? []} getKey={(e) => e.id ?? ""} columns={columns} loading={events.isPending} emptyTitle="No risky event." data-testid="event-table" />}
      <Pagination page={page} size={SECURITY_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={events.isFetching} noun="events" />
    </div>
  );
}
