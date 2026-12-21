import type { Metadata } from "next";
import { Suspense } from "react";
import { DeliveryChallansScreen } from "@/features/delivery-challans/components/DeliveryChallansScreen";

export const metadata: Metadata = { title: "Dispatch" };

// PAGES.md /wholesale/dispatch (WHS-05, WHS-20): the dispatch register of the delivery challans.
export default function Page() {
  return (
    <Suspense>
      <DeliveryChallansScreen variant="dispatch" />
    </Suspense>
  );
}
