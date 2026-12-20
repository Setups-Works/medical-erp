import type { Metadata } from "next";
import { Suspense } from "react";
import { SalesOrdersScreen } from "@/features/sales-orders/components/SalesOrdersScreen";

export const metadata: Metadata = { title: "Sales orders" };

// PAGES.md routes /sales/orders and /sales/orders?status=pending (WHS-01, WHS-02): the status filter is read from the query.
export default function Page() {
  return (
    <Suspense>
      <SalesOrdersScreen />
    </Suspense>
  );
}
