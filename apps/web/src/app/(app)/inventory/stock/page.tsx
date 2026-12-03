import type { Metadata } from "next";
import { Suspense } from "react";
import { StockOverviewScreen } from "@/features/inventory/components/StockOverviewScreen";

export const metadata: Metadata = { title: "Stock overview" };

// ?view=NEAR_EXPIRY | EXPIRED | IN_STOCK opens a filtered list (the dashboard tiles link here).
export default function Page() {
  return (
    <Suspense>
      <StockOverviewScreen />
    </Suspense>
  );
}
