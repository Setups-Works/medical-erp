"use client";

import { useState } from "react";
import type { WebhookList } from "@marunthagam/api-client";
import { Badge, Button, Callout, Select } from "@marunthagam/ui";
import { toast } from "sonner";
import { formatDateTime } from "@/features/reports/utils";
import { problemMessage } from "@/lib/problem";
import { useResendMessage, useWebhookMessages, type MessageStatus } from "../queries";
import { MESSAGE_STATUS } from "../utils";

/** What one webhook sent, newest first, and "send again". */
export function WebhookMessages({ id, list, canSend }: { id: string; list: WebhookList; canSend: boolean }) {
  const [status, setStatus] = useState<MessageStatus | "">("");
  const [page, setPage] = useState(0);
  const messages = useWebhookMessages(id, status, page);
  const resend = useResendMessage();
  const d = messages.data;
  const label = (code?: string) => list.events?.find((e) => e.code === code)?.label ?? "Test message";

  const again = (messageId: string) =>
    resend.mutate({ id, messageId }, { onSuccess: () => toast.success("The message is on its way."), onError: (e) => toast.error(problemMessage(e, "Couldn’t send it again.")) });

  return (
    <section className="flex flex-col gap-3" data-testid="webhook-messages">
      <div className="flex items-center justify-between gap-3">
        <h3 className="text-[14px] font-medium text-ink">Messages</h3>
        <Select
          className="w-36"
          aria-label="Show messages"
          value={status || "ALL"}
          onValueChange={(v) => { setStatus(v === "ALL" ? "" : (v as MessageStatus)); setPage(0); }}
          options={[{ value: "ALL", label: "All" }, ...Object.entries(MESSAGE_STATUS).map(([value, { label: l }]) => ({ value, label: l }))]}
        />
      </div>
      {messages.isError && <Callout tone="critical">{problemMessage(messages.error, "Couldn’t load the messages.")}</Callout>}
      {messages.isPending && <p className="text-[13px] text-ink-3">Loading…</p>}
      {d && !d.items?.length && <p className="text-[13px] text-ink-3">{`No messages. They are kept for ${list.keepDays} days.`}</p>}
      <ul className="flex flex-col divide-y divide-line">
        {d?.items?.map((m) => (
          <li key={m.id} className="flex flex-col gap-1 py-2.5">
            <span className="flex flex-wrap items-center gap-2">
              <span className="text-[13.5px] text-ink">{label(m.event)}</span>
              <Badge tint={MESSAGE_STATUS[m.status ?? ""]?.tint ?? "slate"}>{MESSAGE_STATUS[m.status ?? ""]?.label ?? m.status}</Badge>
              {canSend && m.status !== "WAITING" && <Button size="sm" variant="ghost" className="ml-auto" disabled={resend.isPending} onClick={() => again(m.id ?? "")}>Send again</Button>}
            </span>
            <span className="text-[12.5px] text-ink-3">{`${formatDateTime(m.occurredAt ?? "")} · ${m.attempts === 1 ? "1 try" : `${m.attempts} tries`}`}</span>
            {m.problem && <span className="text-[12.5px] text-danger">{m.problem}</span>}
            {m.status === "WAITING" && (m.attempts ?? 0) > 0 && m.nextAttemptAt && <span className="text-[12.5px] text-ink-3">{`Next try ${formatDateTime(m.nextAttemptAt)}`}</span>}
          </li>
        ))}
      </ul>
      {(d?.totalPages ?? 0) > 1 && (
        <div className="flex items-center justify-between gap-2 text-[12.5px] text-ink-3">
          <Button size="sm" variant="outline" disabled={page === 0} onClick={() => setPage(page - 1)}>Newer</Button>
          <span>{`Page ${page + 1} of ${d?.totalPages}`}</span>
          <Button size="sm" variant="outline" disabled={page + 1 >= (d?.totalPages ?? 0)} onClick={() => setPage(page + 1)}>Older</Button>
        </div>
      )}
    </section>
  );
}
