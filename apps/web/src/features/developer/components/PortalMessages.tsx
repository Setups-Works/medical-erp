"use client";

import { useState } from "react";
import Link from "next/link";
import type { WebhookList, WebhookMessage } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataTable, Select, type TableColumn } from "@marunthagam/ui";
import { toast } from "sonner";
import { formatDateTime } from "@/features/reports/utils";
import { problemMessage } from "@/lib/problem";
import { useAllMessages, useResendMessage, type MessageFilters, type MessageStatus } from "../queries";
import { MESSAGE_STATUS } from "../utils";

const ALL = "ALL";

/** What every webhook sent, in one list. */
export function PortalMessages({ list }: { list: WebhookList }) {
  const [filters, setFilters] = useState<MessageFilters>({ webhookId: "", event: "", status: "" });
  const [page, setPage] = useState(0);
  const messages = useAllMessages(filters, page);
  const resend = useResendMessage();
  const d = messages.data;
  const set = (patch: Partial<MessageFilters>) => { setFilters({ ...filters, ...patch }); setPage(0); };
  const webhook = (id?: string) => list.items?.find((w) => w.id === id);
  const again = (m: WebhookMessage) =>
    resend.mutate({ id: m.webhookId ?? "", messageId: m.id ?? "" }, { onSuccess: () => toast.success("The message is on its way."), onError: (e) => toast.error(problemMessage(e, "Couldn’t send it again.")) });

  const columns: TableColumn<WebhookMessage>[] = [
    { key: "event", header: "Message", className: "py-2 min-w-[180px]", cell: (m) => <span className="flex flex-col"><span className="text-ink">{list.events?.find((e) => e.code === m.event)?.label ?? "Test message"}</span><span className="text-[12px] text-ink-3" translate="no">{webhook(m.webhookId)?.name}</span></span> },
    { key: "status", header: "Status", className: "py-2 min-w-[150px]", cell: (m) => <span className="flex flex-col items-start gap-0.5"><Badge tint={MESSAGE_STATUS[m.status ?? ""]?.tint ?? "slate"}>{MESSAGE_STATUS[m.status ?? ""]?.label ?? m.status}</Badge>{m.problem && <span className="text-[12px] text-ink-3">{m.problem}</span>}</span> },
    { key: "tries", header: "Tries", numeric: true, cell: (m) => m.attempts },
    { key: "when", header: "Happened", className: "whitespace-nowrap", cell: (m) => formatDateTime(m.occurredAt ?? "") },
    { key: "again", header: <span className="sr-only">Send again</span>, cell: (m) => list.canManage && m.status !== "WAITING" && webhook(m.webhookId)?.enabled && <Button size="sm" variant="ghost" disabled={resend.isPending} onClick={() => again(m)}>Send again</Button> },
  ];

  return (
    <div className="flex flex-col gap-4">
      <p className="text-[13.5px] text-ink-2">Webhooks tell your program at once when something happens. Add and test them in <Link className="underline underline-offset-2" href="/admin/webhooks/">Webhooks</Link>. Messages are kept for {list.keepDays} days.</p>
      <div className="flex flex-wrap gap-2">
        <Select className="w-44" aria-label="Webhook" value={filters.webhookId || ALL} onValueChange={(v) => set({ webhookId: v === ALL ? "" : v })} options={[{ value: ALL, label: "All webhooks" }, ...(list.items ?? []).map((w) => ({ value: w.id ?? "", label: w.name ?? "" }))]} />
        <Select className="w-60" aria-label="Kind of message" value={filters.event || ALL} onValueChange={(v) => set({ event: v === ALL ? "" : v })} options={[{ value: ALL, label: "All messages" }, ...(list.events ?? []).map((e) => ({ value: e.code ?? "", label: e.label ?? "" }))]} />
        <Select className="w-36" aria-label="Status" value={filters.status || ALL} onValueChange={(v) => set({ status: v === ALL ? "" : (v as MessageStatus) })} options={[{ value: ALL, label: "Any status" }, ...Object.entries(MESSAGE_STATUS).map(([value, s]) => ({ value, label: s.label }))]} />
      </div>
      {messages.isError ? (
        <Callout tone="critical">{problemMessage(messages.error, "Couldn’t load the messages.")}</Callout>
      ) : (
        <DataTable label="Messages" rows={d?.items ?? []} getKey={(m) => m.id ?? ""} columns={columns} loading={messages.isPending} emptyTitle="No messages." data-testid="portal-messages" />
      )}
      {(d?.totalPages ?? 0) > 1 && (
        <div className="flex items-center justify-end gap-3 text-[13px] text-ink-3">
          <Button size="sm" variant="outline" disabled={page === 0} onClick={() => setPage(page - 1)}>Newer</Button>
          <span>{`Page ${page + 1} of ${d?.totalPages}`}</span>
          <Button size="sm" variant="outline" disabled={page + 1 >= (d?.totalPages ?? 0)} onClick={() => setPage(page + 1)}>Older</Button>
        </div>
      )}
    </div>
  );
}
