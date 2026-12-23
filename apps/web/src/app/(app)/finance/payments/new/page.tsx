import type { Metadata } from "next";
import { Suspense } from "react";
import { NewPaymentScreen } from "@/features/payment/components/NewPaymentScreen";

export const metadata: Metadata = { title: "Record a payment" };

// PAGES.md route /finance/payments/new?type=supplier; the type and supplier are query parameters, so it suits the static export.
export default function Page() {
  return (
    <Suspense>
      <NewPaymentScreen />
    </Suspense>
  );
}
