import type { Metadata } from "next";
import { Suspense } from "react";
import { InvoicePrintScreen } from "@/features/sales/components/InvoicePrintScreen";

export const metadata: Metadata = { title: "Print invoice" };

// PAGES.md route /sales/invoices/[id]/print; served as /sales/invoices/print?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <InvoicePrintScreen />
    </Suspense>
  );
}
