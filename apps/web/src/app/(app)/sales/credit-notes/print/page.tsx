import type { Metadata } from "next";
import { Suspense } from "react";
import { CreditNotePrintScreen } from "@/features/returns/components/CreditNotePrintScreen";

export const metadata: Metadata = { title: "Print credit note" };

// Served as /sales/credit-notes/print?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <CreditNotePrintScreen />
    </Suspense>
  );
}
