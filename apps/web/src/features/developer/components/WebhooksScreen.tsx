"use client";

import { useState } from "react";
import type { Webhook, WebhookSecret } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataTable, PageHeader, Sheet, formatCount, type TableColumn } from "@marunthagam/ui";
import { formatDateTime } from "@/features/reports/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useWebhooks } from "../queries";
import { SecretNotice } from "./SecretNotice";
import { WebhookForm } from "./WebhookForm";
import { WebhookSheet } from "./WebhookSheet";

const COLUMNS: TableColumn<Webhook>[] = [
  { key: "name", header: "Name", className: "py-2 min-w-[160px]", cell: (w) => <span className="flex flex-col" translate="no"><span className="font-medium text-ink">{w.name}</span><span className="max-w-[320px] truncate text-[12px] text-ink-3">{w.url}</span></span> },
  { key: "status", header: "Status", cell: (w) => <Badge tint={w.enabled ? "green" : w.stoppedReason ? "red" : "slate"}>{w.enabled ? "On" : w.stoppedReason ? "Stopped" : "Off"}</Badge> },
  { key: "events", header: "Sends", cell: (w) => (w.events?.length === 1 ? "1 thing" : `${w.events?.length} things`) },
  { key: "last", header: "Last received", className: "whitespace-nowrap", cell: (w) => (w.lastDeliveredAt ? formatDateTime(w.lastDeliveredAt) : "Nothing yet") },
  { key: "waiting", header: "Waiting", numeric: true, cell: (w) => formatCount(w.waiting ?? 0) },
  { key: "failed", header: "Failed", numeric: true, cell: (w) => formatCount(w.failed ?? 0) },
];

/** /admin/webhooks (ADM-12, INT-05): messages to other programs when something happens here. */
export function WebhooksScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("developer.webhook.view");
  const hooks = useWebhooks(allowed);
  const [adding, setAdding] = useState(false);
  const [openId, setOpenId] = useState<string | null>(null);
  const [secret, setSecret] = useState<WebhookSecret | null>(null);
  const d = hooks.data;
  const show = (made: WebhookSecret) => {
    setAdding(false);
    setSecret(made);
  };
  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        eyebrow="Administration"
        title="Webhooks"
        description="Tell another program at once when a bill, an order, a purchase or a payment happens. Messages carry no names or amounts."
        className="mb-2"
        actions={d?.canManage && <Button disabled={!d.ready} onClick={() => setAdding(true)}>New webhook</Button>}
      />
      {!allowed && !permissions.isPending && <Callout tone="warning">You don&rsquo;t have permission to see webhooks. Ask the business owner if you need it.</Callout>}
      {d?.ready === false && <Callout tone="warning">Webhooks can&rsquo;t be added yet: this server has no key to protect their secrets. Ask Marunthagam support to set it up.</Callout>}
      {secret && (
        <SecretNotice
          title="Copy the secret now: it is not shown again"
          rows={[{ label: "Secret", value: secret.secret ?? "", testId: "webhook-secret" }]}
          note="The program uses it to check that a message really comes from Marunthagam."
          onDone={() => setSecret(null)}
        />
      )}
      {hooks.isError && <Callout tone="critical">{problemMessage(hooks.error, "Couldn’t load the webhooks.")}</Callout>}
      {allowed && !hooks.isError && (
        <DataTable label="Webhooks" rows={d?.items ?? []} getKey={(w) => w.id ?? ""} columns={COLUMNS} loading={hooks.isPending} onRowClick={(w) => setOpenId(w.id ?? null)} emptyTitle="No webhooks yet." data-testid="webhooks" />
      )}
      {d && (
        <>
          <Sheet open={adding} onOpenChange={setAdding} title="New webhook" description={`A message that isn’t received is tried ${d.tries} times in all.`}>
            <WebhookForm list={d} onMade={show} onCancel={() => setAdding(false)} />
          </Sheet>
          <WebhookSheet key={openId ?? "none"} webhook={d.items?.find((w) => w.id === openId) ?? null} list={d} onClose={() => setOpenId(null)} onSecret={show} />
        </>
      )}
    </div>
  );
}
