"use client";

import { useState } from "react";
import { Badge, Button, Callout, DataTable, Pagination, formatDate, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { PORTAL_PAGE_SIZE, usePortalOrders, useSessionEnd } from "../queries";
import { portalOrderStatus } from "../utils";
import { PortalOrderDialog } from "./PortalOrderDialog";

export function PortalOrders({ distributor, openId, onOpen }: { distributor: string; openId: string | null; onOpen: (id: string | null) => void }) {
  const [page, setPage] = useState(0);
  const orders = usePortalOrders(page);
  useSessionEnd(orders.error);
  return (
    <div className="flex flex-col gap-3">
      {orders.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void orders.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(orders.error, "Couldn't load your orders.")}
        </Callout>
      ) : (
        <>
          <DataTable
            label="Your orders"
            data-testid="portal-orders"
            rows={orders.data?.items ?? []}
            getKey={(o) => o.id ?? ""}
            loading={orders.isPending}
            emptyTitle="No orders yet."
            columns={[
              {
                key: "no",
                header: "Order",
                cell: (o) => (
                  <Button size="sm" variant="ghost" className="font-mono" onClick={() => onOpen(o.id ?? null)} aria-label={`Open order ${o.orderNo}`}>
                    {o.orderNo}
                  </Button>
                ),
              },
              { key: "date", header: "Date", cell: (o) => (o.orderDate ? formatDate(o.orderDate) : "") },
              { key: "lines", header: "Medicines", numeric: true, cell: (o) => o.lineCount },
              { key: "total", header: "Before GST", numeric: true, cell: (o) => (o.total ? formatMoney(o.total) : "") },
              { key: "status", header: "Status", cell: (o) => <Badge tint={portalOrderStatus(o.status).tint}>{portalOrderStatus(o.status).label}</Badge> },
            ]}
          />
          {(orders.data?.totalPages ?? 0) > 1 && <Pagination page={page} size={PORTAL_PAGE_SIZE} totalItems={orders.data?.totalItems ?? 0} totalPages={orders.data?.totalPages ?? 0} onPageChange={setPage} busy={orders.isFetching} noun="orders" />}
        </>
      )}
      <PortalOrderDialog id={openId} distributor={distributor} onClose={() => onOpen(null)} />
    </div>
  );
}
