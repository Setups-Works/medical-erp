import { Card, EmptyState, formatCount, formatMoney } from "@meno/ui";
import Link from "next/link";
import { customerOutstandingHref } from "@/features/party/utils";
import type { WholesaleCreditBreaches } from "../wholesaleDashboard";

/** Customers past their credit limit (DSH-03): the counts and the worst five, with the open credit limit page one link away. */
export function WholesaleCreditBreachesCard({ breaches }: { breaches: WholesaleCreditBreaches }) {
  const top = breaches.top ?? [];
  return (
    <Card className="flex flex-col gap-4" data-testid="wholesale-credit-breaches">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="text-[14px] font-medium text-ink">Credit limit breaches</h2>
        <Link href="/wholesale/credit/" className="text-[13px] text-ink-2 underline underline-offset-2 hover:text-ink">
          Open credit limits
        </Link>
      </div>
      <dl className="grid grid-cols-2 gap-4">
        <div>
          <dt className="text-[13px] text-ink-3">Over the limit</dt>
          <dd className="text-[22px] font-medium tabular-nums text-ink" data-testid="breaches-over">
            {formatCount(breaches.overLimit)}
          </dd>
        </div>
        <div>
          <dt className="text-[13px] text-ink-3">Near the limit</dt>
          <dd className="text-[22px] font-medium tabular-nums text-ink" data-testid="breaches-near">
            {formatCount(breaches.nearLimit)}
          </dd>
        </div>
      </dl>
      {top.length === 0 ? (
        <EmptyState title="No customer is over their credit limit." />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="breaches-top">
          {top.map((b) => (
            <li key={b.customerId} className="flex flex-col gap-1 px-4 py-3">
              <div className="flex flex-wrap items-baseline gap-x-4 gap-y-1">
                <Link href={customerOutstandingHref(b.customerId ?? "")} className="min-w-0 flex-1 truncate text-ink underline-offset-2 hover:underline">
                  {b.name}
                </Link>
                <span className="font-mono tabular-nums text-critical">{formatMoney(b.overBy)} over</span>
              </div>
              <span className="text-[12.5px] text-ink-3">
                Owes {formatMoney(b.outstanding)} against a limit of {formatMoney(b.creditLimit)}
              </span>
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}
