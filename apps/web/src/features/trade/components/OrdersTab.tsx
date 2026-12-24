"use client";

import { useState } from "react";
import { Badge, Button, Callout, DataTable, Pagination, Segmented, formatDate, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { TRADE_PAGE_SIZE, useDistributorOrders } from "../queries";
import { tradeStatus } from "../utils";
import { DistributorOrderDrawer } from "./DistributorOrderDrawer";

const ALL = "ALL";
const FILTERS = [
  { value: ALL, label: "All" },
  { value: "WAITING", label: "Waiting" },
  { value: "SENT", label: "Sent" },
  { value: "ACCEPTED", label: "Confirmed" },
  { value: "REFUSED", label: "Refused" },
  { value: "WITHDRAWN", label: "Withdrawn" },
];

type Props = { enabled: boolean; canOrder: boolean; hasDistributor: boolean; openId: string | null; onOpen: (id: string | null) => void; onShowDistributors: () => void };

export function OrdersTab({ enabled, canOrder, hasDistributor, openId, onOpen, onShowDistributors }: Props) {
  const [status, setStatus] = useState(ALL);
  const [page, setPage] = useState(0);
  const orders = useDistributorOrders(status === ALL ? undefined : status, page, enabled);
  return (
    <div className="flex flex-col gap-3">
      <Segmented
        aria-label="Status"
        value={status}
        onValueChange={(v) => {
          setStatus(v);
          setPage(0);
        }}
        options={FILTERS}
      />
      {orders.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void orders.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(orders.error, "Couldn't load the orders.")}
        </Callout>
      ) : (
        <>
          {!hasDistributor && !orders.isPending && (orders.data?.totalItems ?? 0) === 0 && (
            <Callout
              action={
                <Button variant="outline" size="sm" onClick={onShowDistributors}>
                  Link a distributor
                </Button>
              }
            >
              Link a distributor first. Then you can order at their live rates and stock.
            </Callout>
          )}
          <DataTable
            label="Distributor orders"
            rows={orders.data?.items ?? []}
            getKey={(r) => r.id ?? ""}
            loading={orders.isPending}
            emptyTitle={status === ALL ? "No orders yet." : "No orders with this status."}
            columns={[
              {
                key: "no",
                header: "Order",
                cell: (r) => (
                  <Button size="sm" variant="ghost" onClick={() => onOpen(r.id ?? null)}>
                    {r.purchaseOrderNo}
                  </Button>
                ),
              },
              { key: "date", header: "Date", cell: (r) => (r.createdAt ? formatDate(r.createdAt) : "") },
              { key: "distributor", header: "Distributor", cell: (r) => r.distributorName },
              { key: "theirs", header: "Their number", cell: (r) => r.salesOrderNo ?? "" },
              { key: "lines", header: "Medicines", numeric: true, cell: (r) => r.lineCount },
              { key: "total", header: "Before GST", numeric: true, cell: (r) => formatMoney(r.total) },
              {
                key: "status",
                header: "Status",
                cell: (r) => {
                  const s = tradeStatus(r.status, r.waitingFor);
                  return <Badge tint={s.tint}>{s.label}</Badge>;
                },
              },
            ]}
          />
          <Pagination page={page} size={TRADE_PAGE_SIZE} totalItems={orders.data?.totalItems ?? 0} totalPages={orders.data?.totalPages ?? 0} onPageChange={setPage} busy={orders.isFetching} noun="orders" />
        </>
      )}
      <DistributorOrderDrawer id={openId} canOrder={canOrder} onClose={() => onOpen(null)} />
    </div>
  );
}
