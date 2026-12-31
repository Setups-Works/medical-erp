"use client";

import { useState } from "react";
import { Button, Callout, Skeleton, cn, formatDate, formatMoney } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCustomerOutstanding } from "../queries";

const DAY = 86_400_000;
const daysUntil = (due: string, today: string) => Math.round((Date.parse(due) - Date.parse(today)) / DAY);

/**
 * A customer's unpaid bills while billing them: what is overdue, what is due later, then each bill, the longest overdue first.
 * `strip`: across the bottom of the billing screen, where the list can be folded away; else a short block in the first dialog.
 * Shown only to people who may see what customers owe.
 */
export function UnpaidBills({ customerId, strip = false }: { customerId: string; strip?: boolean }) {
  const allowed = usePermissions().has("party.outstanding.view");
  const [open, setOpen] = useState(true);
  const query = useCustomerOutstanding(customerId, {}, 0, allowed);
  if (!allowed || !customerId) return null;

  const frame = strip ? "border-t border-line bg-paper px-4 py-2 sm:px-5" : "rounded-ctl border border-line px-3 py-2";
  if (query.isError) {
    return (
      <div className={frame}>
        <Callout tone="warning" action={<Button type="button" variant="outline" size="sm" onClick={() => void query.refetch()}>Try again</Button>}>
          {problemMessage(query.error, "Couldn't load this customer's unpaid bills.")}
        </Callout>
      </div>
    );
  }
  // The last customer's bills must never stand under another name.
  if (!query.data || query.isPlaceholderData) return <div className={frame}><Skeleton className="h-6" /></div>;

  const { invoices: bills = [], totals, totalItems = 0, asOf = "", openingStillOpen } = query.data;
  const overdue = /[1-9]/.test(totals?.overdue ?? "");
  const opening = /[1-9]/.test(openingStillOpen ?? "");
  // An older server sends the amounts without the count: no count is shown then, never a wrong one.
  const late = totals?.overdueCount;
  const count = (n: number) => `${n} ${n === 1 ? "bill" : "bills"}`;
  const cell = "py-1 pr-3 last:pr-0";

  return (
    <section aria-label="Unpaid bills" className={frame} data-testid={strip ? "unpaid-bills" : "unpaid-bills-dialog"}>
      <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-[13px]">
        <h2 className="font-medium text-ink">Unpaid bills{totalItems > 0 ? ` (${totalItems})` : ""}</h2>
        {totalItems === 0 && !opening ? (
          <span className="text-ink-3">Nothing due</span>
        ) : (
          <>
            <span className={overdue ? "text-critical" : "text-ink-3"}>Overdue {late !== undefined && <><span data-testid="unpaid-overdue-count">{count(late)}</span> · </>}<strong className="font-mono font-medium tabular-nums" data-testid="unpaid-overdue">{formatMoney(totals?.overdue ?? "0")}</strong></span>
            <span className="text-ink-3">Due later {late !== undefined && `${count(totalItems - late)} · `}<strong className="font-mono font-medium tabular-nums text-ink" data-testid="unpaid-due">{formatMoney(totals?.notYetDue ?? "0")}</strong></span>
            {opening && <span className="text-ink-3">Opening balance <strong className="font-mono font-medium tabular-nums text-ink">{formatMoney(openingStillOpen)}</strong></span>}
          </>
        )}
        {strip && bills.length > 0 && <Button type="button" variant="ghost" size="sm" className="ml-auto" aria-expanded={open} onClick={() => setOpen(!open)} data-testid="unpaid-toggle">{open ? "Hide bills" : "Show bills"}</Button>}
      </div>
      {bills.length > 0 && (open || !strip) && (
        <div className={cn("mt-1 overflow-auto", strip ? "max-h-36" : "max-h-28")} tabIndex={0} role="group" aria-label="Unpaid bills list">
          <table className="w-full text-left text-[12.5px]">
            <thead className="text-ink-3">
              <tr>
                <th scope="col" className={cn(cell, "font-medium")}>Bill</th>
                <th scope="col" className={cn(cell, "font-medium max-sm:hidden")}>Date</th>
                <th scope="col" className={cn(cell, "font-medium max-sm:hidden")}>Due date</th>
                <th scope="col" className={cn(cell, "font-medium")}>Status</th>
                <th scope="col" className={cn(cell, "text-right font-medium max-sm:hidden")}>Bill amount</th>
                <th scope="col" className={cn(cell, "text-right font-medium")}>Unpaid</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {bills.map((b) => {
                const days = b.daysOverdue ?? 0;
                const left = b.dueDate && asOf ? daysUntil(b.dueDate, asOf) : 0;
                return (
                  <tr key={b.docId} data-testid="unpaid-bill">
                    <td className={cn(cell, "font-mono whitespace-nowrap text-ink")}>{b.docNo}</td>
                    <td className={cn(cell, "whitespace-nowrap text-ink-3 max-sm:hidden")}>{formatDate(b.docDate)}</td>
                    <td className={cn(cell, "whitespace-nowrap text-ink-3 max-sm:hidden")}>{formatDate(b.dueDate)}</td>
                    <td className={cn(cell, "whitespace-nowrap", days > 0 ? "text-critical" : "text-ink-3")}>{days > 0 ? `${days} ${days === 1 ? "day" : "days"} overdue` : left > 0 ? `Due in ${left} ${left === 1 ? "day" : "days"}` : "Due today"}</td>
                    <td className={cn(cell, "text-right font-mono tabular-nums text-ink-3 max-sm:hidden")}>{formatMoney(b.invoiceAmount)}</td>
                    <td className={cn(cell, "text-right font-mono font-medium tabular-nums text-ink")}>{formatMoney(b.openAmount)}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
          {totalItems > bills.length && <p className="py-1 text-[12px] text-ink-3">The {bills.length} oldest of {totalItems} bills. The totals cover all of them.</p>}
        </div>
      )}
    </section>
  );
}
