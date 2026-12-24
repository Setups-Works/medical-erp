import Link from "next/link";
import type { IntelligenceBill } from "@marunthagam/api-client";
import { formatDate, formatMoney } from "@marunthagam/ui";

export function BillList({ bills }: { bills: IntelligenceBill[] }) {
  if (bills.length === 0) return <p className="text-[13px] text-ink-3">No bills at your branches.</p>;
  return (
    <ul className="divide-y divide-line" data-testid="intel-bills">
      {bills.map((b) => (
        <li key={b.invoiceId} className="flex items-baseline justify-between gap-3 py-2 text-[13px]">
          <span className="min-w-0">
            <Link href={`/sales/invoices/detail/?id=${encodeURIComponent(b.invoiceId ?? "")}`} className="font-mono text-ink underline underline-offset-2">{b.docNo}</Link>
            <span className="block text-[12px] text-ink-3">{formatDate(b.date ?? "")} at {b.branchName}{b.qty ? `, ${b.qty} units` : ""}</span>
          </span>
          <span className="tabular-nums text-ink">{formatMoney(b.amount ?? "0")}</span>
        </li>
      ))}
    </ul>
  );
}
