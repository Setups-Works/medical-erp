import type { Metadata } from "next";
import { Suspense } from "react";
import { SalesOrdersScreen } from "@/features/sales-orders/components/SalesOrdersScreen";

export const metadata: Metadata = { title: "Retailer orders" };

// WHS-01 inbox: the sales orders that came in by phone or WhatsApp (the sources the API treats as incoming), drafts first.
export default function Page() {
  return (
    <Suspense>
      <SalesOrdersScreen inbox />
    </Suspense>
  );
}
