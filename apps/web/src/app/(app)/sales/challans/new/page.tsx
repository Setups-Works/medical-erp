import type { Metadata } from "next";
import { Suspense } from "react";
import { NewChallanScreen } from "@/features/delivery-challans/components/NewChallanScreen";

export const metadata: Metadata = { title: "New delivery challan" };

// A sub-page of Delivery challans; ?orderId= opens it on one order (static export, so Suspense).
export default function Page() {
  return (
    <Suspense>
      <NewChallanScreen />
    </Suspense>
  );
}
