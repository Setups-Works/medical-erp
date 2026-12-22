"use client";

import { useSearchParams } from "next/navigation";
import { PendingOrdersScreen } from "./PendingOrdersScreen";
import { SalesOrdersScreen } from "./SalesOrdersScreen";

/** /sales/orders is the order list; /sales/orders?status=pending (WHS-02) is the pending-fulfilment view with pick list and invoice. */
export function SalesOrdersRoute() {
  return useSearchParams().get("status") === "pending" ? <PendingOrdersScreen /> : <SalesOrdersScreen />;
}
