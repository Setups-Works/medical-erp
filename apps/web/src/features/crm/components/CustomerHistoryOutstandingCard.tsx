import Link from "next/link";
import type { CustomerHistoryOutstanding } from "@meno/api-client";
import { Card, formatDate, formatMoney } from "@meno/ui";
import { balanceText, customerOutstandingHref } from "@/features/party/utils";

/** The closing outstanding and overdue amount as of today, with a link to the full outstanding page. Receipts are not recorded yet, so it is before receipts. */
export function CustomerHistoryOutstandingCard({ outstanding, customerId }: { outstanding: CustomerHistoryOutstanding; customerId: string }) {
  return (
    <Card className="flex flex-col gap-2 p-4" data-testid="history-outstanding">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="text-[14px] font-semibold text-ink">Outstanding</h2>
        <span className="text-[12px] text-ink-3">As of {formatDate(outstanding.asOf)}</span>
      </div>
      <dl className="grid grid-cols-2 gap-3">
        <div className="flex flex-col gap-1">
          <dt className="text-[12px] text-ink-3">Owed</dt>
          <dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink">{balanceText(outstanding.amount, outstanding.side)}</dd>
        </div>
        <div className="flex flex-col gap-1">
          <dt className="text-[12px] text-ink-3">Overdue</dt>
          <dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink">{formatMoney(outstanding.overdue)}</dd>
        </div>
      </dl>
      <p className="text-[12px] text-ink-3">Receipts from customers are not recorded yet, so this is before receipts.</p>
      <Link href={customerOutstandingHref(customerId)} className="text-[13px] font-medium text-data underline" data-testid="history-outstanding-link">
        Open the outstanding page
      </Link>
    </Card>
  );
}
