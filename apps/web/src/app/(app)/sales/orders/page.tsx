import type { Metadata } from "next";
import { Suspense } from "react";
import { SalesOrdersRoute } from "@/features/sales-orders/components/SalesOrdersRoute";

export const metadata: Metadata = { title: "Sales orders" };

// PAGES.md routes /sales/orders (WHS-01) and /sales/orders?status=pending (WHS-02, pending fulfilment: pick list and invoice).
export default function Page() {
  return (
    <Suspense>
      <SalesOrdersRoute />
    </Suspense>
  );
}
