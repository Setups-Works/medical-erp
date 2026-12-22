import type { Metadata } from "next";
import { Suspense } from "react";
import { CashBookScreen } from "@/features/finance/components/CashBookScreen";

export const metadata: Metadata = { title: "Cash book" };

// The book (?book=BANK) is a query parameter, so the page suits the static export.
export default function Page() {
  return (
    <Suspense>
      <CashBookScreen />
    </Suspense>
  );
}
