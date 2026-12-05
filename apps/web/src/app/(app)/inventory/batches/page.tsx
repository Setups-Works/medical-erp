import type { Metadata } from "next";
import { Suspense } from "react";
import { BatchStockScreen } from "@/features/inventory/components/BatchStockScreen";

export const metadata: Metadata = { title: "Batch stock" };

// ?view=NEAR_EXPIRY | EXPIRED | IN_STOCK opens a filtered list.
export default function Page() {
  return (
    <Suspense>
      <BatchStockScreen />
    </Suspense>
  );
}
