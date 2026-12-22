import type { Metadata } from "next";
import { Suspense } from "react";
import { CashBankBookScreen } from "@/features/finance/components/CashBankBookScreen";

export const metadata: Metadata = { title: "Bank book" };

// PAGES.md /finance/bank-book (ACC-06, ACX-08): bank transactions. The books screen fixed to the bank book.
export default function Page() {
  return (
    <Suspense>
      <CashBankBookScreen fixed="BANK" />
    </Suspense>
  );
}
