import type { Metadata } from "next";
import { Suspense } from "react";
import { SupplierPaymentsScreen } from "@/features/payment/components/SupplierPaymentsScreen";

export const metadata: Metadata = { title: "Supplier payments" };

// PAGES.md route /finance/payments?supplier=[id]; the supplier is a query parameter, so it already suits the static export.
export default function Page() {
  return (
    <Suspense>
      <SupplierPaymentsScreen />
    </Suspense>
  );
}
