import type { Metadata } from "next";
import { Suspense } from "react";
import { CashBankBookScreen } from "@/features/finance/components/CashBankBookScreen";

export const metadata: Metadata = { title: "Cash book" };

// The book (?book=BANK) is a query parameter, so the page suits the static export.
export default function Page() {
  return (
    <Suspense>
      <CashBankBookScreen />
    </Suspense>
  );
}
