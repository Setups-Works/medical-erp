import type { Metadata } from "next";
import { Suspense } from "react";
import { OrderTrackingScreen } from "@/features/delivery/components/OrderTrackingScreen";

export const metadata: Metadata = { title: "Track your order", robots: { index: false, follow: false }, referrer: "no-referrer" };

// The page behind the link a customer gets (DLV-02; PAGES.md /track/[token]). The site is static, so the token is in ?t=.
export default function Page() {
  return (
    <Suspense>
      <OrderTrackingScreen />
    </Suspense>
  );
}
