import type { Metadata } from "next";
import { Suspense } from "react";
import { WholesaleInvoiceScreen } from "@/features/wholesaleInvoice/components/WholesaleInvoiceScreen";

export const metadata: Metadata = { title: "Wholesale invoice" };

// PAGES.md route /wholesale/invoices/[id]; served as /wholesale/invoices/detail?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <WholesaleInvoiceScreen />
    </Suspense>
  );
}
