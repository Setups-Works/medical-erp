import type { Metadata } from "next";
import { Suspense } from "react";
import { CustomerReceiptsScreen } from "@/features/payment/components/CustomerReceiptsScreen";

export const metadata: Metadata = { title: "Customer receipts" };

// PAGES.md route /finance/receipts?type=collection; the customer is a query parameter, so it suits the static export.
export default function Page() {
  return (
    <Suspense>
      <CustomerReceiptsScreen />
    </Suspense>
  );
}
