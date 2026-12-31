"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { PageHeader, Segmented } from "@marunthagam/ui";
import { BankDashboard } from "./BankDashboard";
import { BooksGate } from "./BooksGate";
import { MoneyBookView } from "./MoneyBookView";

/** /finance/cash-book (ACC-06): the cash book, or the bank book with ?book=BANK, as a page of its own over the books API; /finance/bank-book fixes it to the bank book. */
export function CashBankBookScreen({ fixed }: { fixed?: "BANK" } = {}) {
  const router = useRouter();
  const book = useSearchParams().get("book");
  const kind = fixed ?? (book === "BANK" ? "BANK" : "CASH");
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="Finance" title={kind === "BANK" ? "Bank book" : "Cash book"} description="Every receipt and payment with a running balance, from the opening to the closing." className="mb-0" />
      <BooksGate>
        {!fixed && <Segmented aria-label="Book" value={kind} onValueChange={(v) => router.replace(`/finance/cash-book/?book=${v}`)} options={[{ value: "CASH", label: "Cash book" }, { value: "BANK", label: "Bank book" }]} />}
        {fixed === "BANK" && <BankDashboard />}
        <MoneyBookView kind={kind} />
      </BooksGate>
    </div>
  );
}
