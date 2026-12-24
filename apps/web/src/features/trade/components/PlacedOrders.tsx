"use client";

import Link from "next/link";
import type { MarketplaceOrder } from "@marunthagam/api-client";
import { Callout, DataTable, formatMoney, StatusText } from "@marunthagam/ui";
import { orderHref } from "@/features/purchase/utils";
import { placedStatus } from "../marketplaceUtils";

/** What became of the basket: one order per distributor, and what the person still has to do for each. */
export function PlacedOrders({ orders }: { orders: MarketplaceOrder[] }) {
  const failed = orders.filter((o) => o.status === "FAILED").length;
  return (
    <section className="flex flex-col gap-3" aria-label="Orders placed" data-testid="market-placed">
      <Callout tone={failed ? "warning" : "success"}>
        {failed ? `${failed} of ${orders.length} orders couldn't be placed. Those medicines are still in the basket; place them again.` : orders.length === 1 ? "The order is placed." : `${orders.length} orders are placed.`}
      </Callout>
      <DataTable
        label="Orders placed"
        rows={orders}
        getKey={(o) => `${o.distributorName}-${o.purchaseOrderId ?? "failed"}`}
        emptyTitle="No orders."
        columns={[
          { key: "who", header: "Distributor", cell: (o) => o.distributorName },
          {
            key: "no",
            header: "Order",
            cell: (o) =>
              o.purchaseOrderId ? (
                <Link href={orderHref(o.purchaseOrderId)} className="font-mono text-ink underline">
                  {o.purchaseOrderNo}
                </Link>
              ) : null,
          },
          { key: "total", header: "Before GST", numeric: true, cell: (o) => (o.total ? formatMoney(o.total) : "") },
          {
            key: "status",
            header: "Status",
            cell: (o) => {
              const s = placedStatus(o);
              return (
                <span className="flex flex-wrap items-center gap-2 py-1">
                  <StatusText tint={s.tint}>{s.label}</StatusText>
                  <span className="text-[12.5px] text-ink-3">{s.next}</span>
                </span>
              );
            },
          },
        ]}
      />
    </section>
  );
}
