"use client";

import { useEffect, useState } from "react";
import type { WhatsAppMessage } from "@marunthagam/api-client";
import { Badge, Callout, DataTable, Pagination, Segmented, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { WHATSAPP_PAGE_SIZE, useWhatsAppMessages, useWhatsAppSummary } from "../queries";
import { STATUS_LABEL, STATUS_TINT } from "../utils";

const ALL = "ALL";

/** Every message of the month, newest first: template, category, branch, the last four digits of the number, status, reason and cost. */
export function MessagesPanel({ month }: { month: string }) {
  const summary = useWhatsAppSummary(month);
  const current = month || summary.data?.month || "";
  const [status, setStatus] = useState(ALL);
  const [page, setPage] = useState(0);
  const list = useWhatsAppMessages(current, status === ALL ? "" : status, page, Boolean(current));
  useEffect(() => setPage(0), [status, current]);
  const d = list.data;
  const columns: TableColumn<WhatsAppMessage>[] = [
    { key: "at", header: "When", cell: (m) => `${formatDate((m.sentAt ?? "").slice(0, 10))} ${(m.sentAt ?? "").slice(11, 16)} UTC` },
    { key: "tpl", header: "Template", cell: (m) => <span className="font-mono text-[13px]">{m.template}</span> },
    { key: "cat", header: "Category", cell: (m) => (summary.data?.categories ?? []).find((c) => c.code === m.category)?.label ?? m.category },
    { key: "branch", header: "Branch", cell: (m) => m.branch },
    { key: "to", header: "To", cell: (m) => <span className="font-mono">{m.to}</span> },
    { key: "status", header: "Status", cell: (m) => <><Badge tint={STATUS_TINT[m.status ?? "SENT"]}>{STATUS_LABEL[m.status ?? "SENT"]}</Badge>{m.reason && <span className="block text-[12px] text-ink-3">{m.reason}</span>}</> },
    { key: "cost", header: "Cost", numeric: true, cell: (m) => formatMoney(m.cost) },
  ];
  return (
    <div className="flex flex-col gap-3" data-testid="wa-messages">
      <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={[{ value: ALL, label: "All" }, { value: "SENT", label: "Sent" }, { value: "FAILED", label: "Failed" }, { value: "BLOCKED", label: "Stopped by the cap" }]} />
      {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the messages.")}</Callout> : (
        <DataTable label="WhatsApp messages" rows={d?.items ?? []} getKey={(m) => m.id ?? ""} columns={columns} loading={list.isPending} emptyTitle="No messages this month." data-testid="wa-message-table" />
      )}
      <Pagination page={page} size={WHATSAPP_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="messages" />
    </div>
  );
}
