import type { Metadata } from "next";
import { Suspense } from "react";
import { OrderDetailsScreen } from "@/features/purchase/components/OrderDetailsScreen";

export const metadata: Metadata = { title: "Purchase order" };

// PAGES.md route /purchase/orders/[id]; served as /purchase/orders/detail?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <OrderDetailsScreen />
    </Suspense>
  );
}
