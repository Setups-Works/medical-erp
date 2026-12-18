import type { Metadata } from "next";
import { Suspense } from "react";
import { CustomerLedgerScreen } from "@/features/party/components/CustomerLedgerScreen";

export const metadata: Metadata = { title: "Customer ledger" };

// PAGES.md route /masters/customers/[id]/ledger; served as /masters/customers/ledger?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <CustomerLedgerScreen />
    </Suspense>
  );
}
