import { Card, EmptyState, formatCount, formatMoney } from "@meno/ui";
import Link from "next/link";
import { customerOutstandingHref } from "@/features/party/utils";
import { relativeWidths, type WholesaleReceivables } from "../wholesaleDashboard";
import { DashboardBarRow } from "./DashboardBarRow";

/**
 * What customers owe (DSH-03): the total and the overdue part, the age of what is owed, and the biggest debtors, each
 * linking to that customer's outstanding page. Figures are the server's decimal strings (the same as the Customer
 * outstanding page, receipts and credit notes taken off), never added up here.
 */
export function WholesaleReceivablesCard({ receivables }: { receivables: WholesaleReceivables }) {
  const ageing = receivables.ageing ?? [];
  const debtors = receivables.topDebtors ?? [];
  const ageingWidths = relativeWidths(ageing.map((b) => b.amount));
  const debtorWidths = relativeWidths(debtors.map((d) => d.outstanding));
  return (
    <Card className="flex flex-col gap-4" data-testid="wholesale-receivables">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="text-[14px] font-medium text-ink">Receivables</h2>
        <Link href="/wholesale/credit/" className="text-[13px] text-ink-2 underline underline-offset-2 hover:text-ink">
          Credit limits
        </Link>
      </div>
      <dl className="grid grid-cols-2 gap-4">
        <div>
          <dt className="text-[13px] text-ink-3">Customers owe you</dt>
          <dd className="break-words text-[22px] font-medium tabular-nums text-ink" data-testid="receivables-total">
            {formatMoney(receivables.total)}
          </dd>
          <dd className="text-[12.5px] text-ink-3">{receivables.customers === 1 ? "1 customer" : `${formatCount(receivables.customers)} customers`}</dd>
        </div>
        <div>
          <dt className="text-[13px] text-ink-3">Overdue</dt>
          <dd className="break-words text-[22px] font-medium tabular-nums text-ink" data-testid="receivables-overdue">
            {formatMoney(receivables.overdue)}
          </dd>
        </div>
      </dl>
      <section aria-labelledby="receivables-ageing-title" className="flex flex-col gap-2">
        <h3 id="receivables-ageing-title" className="text-[13px] font-medium text-ink-3">
          By age
        </h3>
        {ageing.length === 0 ? (
          <p className="text-[13.5px] text-ink-3">Nothing is owed.</p>
        ) : (
          <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="receivables-ageing">
            {ageing.map((b, i) => (
              <DashboardBarRow key={b.label} label={b.label} value={formatMoney(b.amount)} width={ageingWidths[i] ?? 0} />
            ))}
          </ul>
        )}
      </section>
      <section aria-labelledby="receivables-debtors-title" className="flex flex-col gap-2">
        <h3 id="receivables-debtors-title" className="text-[13px] font-medium text-ink-3">
          Biggest debtors
        </h3>
        {debtors.length === 0 ? (
          <EmptyState title="No customer owes you anything." />
        ) : (
          <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="receivables-debtors">
            {debtors.map((d, i) => (
              <DashboardBarRow
                key={d.customerId}
                label={
                  <Link href={customerOutstandingHref(d.customerId ?? "")} className="underline-offset-2 hover:underline">
                    {d.name}
                  </Link>
                }
                note={d.overdue && Number(d.overdue) > 0 ? `${formatMoney(d.overdue)} overdue` : undefined}
                value={formatMoney(d.outstanding)}
                width={debtorWidths[i] ?? 0}
              />
            ))}
          </ul>
        )}
      </section>
    </Card>
  );
}
