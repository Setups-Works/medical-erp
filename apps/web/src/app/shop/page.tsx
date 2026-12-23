import type { Metadata } from "next";
import { Suspense } from "react";
import { ShopScreen } from "@/features/onlineOrders/components/ShopScreen";

export const metadata: Metadata = { title: "Order medicines", robots: { index: false } };

export default function Page() {
  return (
    <Suspense>
      <ShopScreen />
    </Suspense>
  );
}
