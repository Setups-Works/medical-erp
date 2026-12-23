import type { Metadata } from "next";
import { Suspense } from "react";
import { InvoiceVerifyScreen } from "@/features/sales/components/InvoiceVerifyScreen";

export const metadata: Metadata = { title: "Check an invoice" };

export default function Page() {
  return (
    <Suspense>
      <InvoiceVerifyScreen />
    </Suspense>
  );
}
