import type { Metadata } from "next";
import { Suspense } from "react";
import { SupplierLedgerScreen } from "@/features/party/components/SupplierLedgerScreen";

export const metadata: Metadata = { title: "Supplier ledger" };

// PAGES.md route /masters/suppliers/[id]/ledger; served as /masters/suppliers/ledger?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <SupplierLedgerScreen />
    </Suspense>
  );
}
