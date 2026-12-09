import type { Metadata } from "next";
import { Suspense } from "react";
import { SalesInvoiceDetailsScreen } from "@/features/sales/components/SalesInvoiceDetailsScreen";

export const metadata: Metadata = { title: "Sales invoice" };

// PAGES.md route /sales/invoices/[id]; served as /sales/invoices/detail?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <SalesInvoiceDetailsScreen />
    </Suspense>
  );
}
