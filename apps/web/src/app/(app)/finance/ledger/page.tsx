import type { Metadata } from "next";
import { Suspense } from "react";
import { GeneralLedgerScreen } from "@/features/finance/components/GeneralLedgerScreen";

export const metadata: Metadata = { title: "General ledger" };

// The ledger is a query parameter (?id=), so the page suits the static export.
export default function Page() {
  return (
    <Suspense>
      <GeneralLedgerScreen />
    </Suspense>
  );
}
