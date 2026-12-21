import type { Metadata } from "next";
import { Suspense } from "react";
import { DeliveryChallansScreen } from "@/features/delivery-challans/components/DeliveryChallansScreen";

export const metadata: Metadata = { title: "Delivery challans" };

// PAGES.md /sales/challans (DOC-01, WHS-05): the status filter can be read from ?status= (static export, so Suspense).
export default function Page() {
  return (
    <Suspense>
      <DeliveryChallansScreen variant="challans" />
    </Suspense>
  );
}
