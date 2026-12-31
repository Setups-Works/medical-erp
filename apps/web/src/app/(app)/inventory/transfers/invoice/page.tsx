import type { Metadata } from "next";
import { Suspense } from "react";
import { TransferInvoiceScreen } from "@/features/transfers/components/TransferInvoiceScreen";

export const metadata: Metadata = { title: "Transfer tax invoice" };

// Served as /inventory/transfers/invoice?id= (static export, ADR-0003); id is the transfer's.
export default function Page() {
  return (
    <Suspense>
      <TransferInvoiceScreen />
    </Suspense>
  );
}
