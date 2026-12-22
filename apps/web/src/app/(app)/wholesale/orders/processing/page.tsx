import type { Metadata } from "next";
import { PendingOrdersScreen } from "@/features/sales-orders/components/PendingOrdersScreen";

export const metadata: Metadata = { title: "Sales order processing" };

// WHS-02: the warehouse's working view of the confirmed orders (pick list, invoice what is ready, backorder); same API as /sales/orders?status=pending.
export default function Page() {
  return <PendingOrdersScreen processing />;
}
