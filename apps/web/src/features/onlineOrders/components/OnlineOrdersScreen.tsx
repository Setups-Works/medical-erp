"use client";

import { useState } from "react";
import { Badge, Button, Callout, Card, EmptyState, formatDate, PageHeader, Pagination, Select, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useChannels, useOnlineOrders } from "../queries";
import { ChannelCard } from "./ChannelCard";
import { OrderPanel } from "./OrderPanel";

const STATUSES = ["NEW", "ACCEPTED", "READY", "DISPATCHED", "COMPLETED", "REJECTED", "CANCELLED"];

/** /orders/online (OMN-02, OMN-03, OMN-04, INT-06): orders from outside, worked into draft bills at the counter. */
export function OnlineOrdersScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("online.order.view");
  const [status, setStatus] = useState("ALL");
  const [page, setPage] = useState(0);
  const [chosen, setChosen] = useState("");
  const orders = useOnlineOrders(status === "ALL" ? "" : status, page, allowed);
  const channels = useChannels(allowed);
  const header = <PageHeader eyebrow="Sales" title="Online orders" description="Orders from your order page, WhatsApp, marketplaces and online shops." />;
  if (!permissions.isPending && !allowed) return <div className="flex flex-col gap-4">{header}<Callout tone="warning">You don’t have access to online orders.</Callout></div>;
  const items = orders.data?.items ?? [];
  return (
    <div className="flex max-w-4xl flex-col gap-4">
      {header}
      <Tabs defaultValue="orders">
        <TabsList aria-label="Online orders">
          <TabsTrigger value="orders">Orders</TabsTrigger>
          <TabsTrigger value="channels">Channels</TabsTrigger>
        </TabsList>
        <TabsContent value="orders">
          <div className="flex flex-col gap-3">
            <div className="max-w-xs">
              <Select aria-label="Status" value={status} onValueChange={(v) => { setStatus(v); setPage(0); }} options={[{ value: "ALL", label: "All orders" }, ...STATUSES.map((s) => ({ value: s, label: s }))]} />
            </div>
            {orders.isError && <Callout tone="warning">{problemMessage(orders.error)}</Callout>}
            {orders.isPending && <Skeleton className="h-32" />}
            {orders.data && items.length === 0 && <EmptyState title="No orders here yet. Switch a channel on to start taking them." />}
            {items.map((o) => (
              <Card key={o.id} className="flex flex-wrap items-center justify-between gap-2 p-3 text-[13px] text-ink-2" data-testid={`order-${o.externalRef}`}>
                <span><span className="font-medium text-ink">{o.customerName}</span> · {o.channel} · {o.lines} {o.lines === 1 ? "line" : "lines"} · {formatDate(o.receivedAt ?? "")}</span>
                <span className="flex items-center gap-2">{o.hasPrescription && <Badge>Prescription</Badge>}<Badge>{o.status}</Badge>
                  <Button size="sm" variant="ghost" onClick={() => setChosen(o.id ?? "")} aria-label={`Open order of ${o.customerName}`}>Open</Button></span>
              </Card>
            ))}
            {(orders.data?.totalPages ?? 0) > 1 && <Pagination page={page} size={orders.data?.size ?? 25} totalItems={orders.data?.totalItems ?? 0} totalPages={orders.data?.totalPages ?? 1} onPageChange={setPage} />}
            {chosen && <OrderPanel id={chosen} />}
          </div>
        </TabsContent>
        <TabsContent value="channels">
          <div className="grid gap-3 sm:grid-cols-2">
            {channels.isError && <Callout tone="warning">{problemMessage(channels.error)}</Callout>}
            {channels.isPending && <Skeleton className="h-48" />}
            {(channels.data?.items ?? []).map((c) => <ChannelCard key={`${c.code}-${c.version}`} channel={c} branches={channels.data?.branches ?? []} canManage={!!channels.data?.canManage} />)}
          </div>
        </TabsContent>
      </Tabs>
    </div>
  );
}
