import type { Metadata } from "next";
import { Suspense } from "react";
import { InvoiceFormRoute } from "@/features/sales/components/InvoiceFormRoute";

export const metadata: Metadata = { title: "New sales invoice" };

// ?draft= opens a saved draft.
export default function Page() {
  return (
    <Suspense>
      <InvoiceFormRoute />
    </Suspense>
  );
}
