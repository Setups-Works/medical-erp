import type { Metadata } from "next";
import { Suspense } from "react";
import { EditSalesOrderRoute } from "@/features/sales-orders/components/EditSalesOrderRoute";

export const metadata: Metadata = { title: "Change sales order" };

// Served as /sales/orders/edit?id= (static export, ADR-0003), reached from the drawer of a draft.
export default function Page() {
  return (
    <Suspense>
      <EditSalesOrderRoute />
    </Suspense>
  );
}
