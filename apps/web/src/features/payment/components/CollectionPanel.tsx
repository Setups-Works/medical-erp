"use client";

import Link from "next/link";
import { isApiError, type CustomerOutstandingInvoice } from "@marunthagam/api-client";
import { Button, Callout, Card, DataTable, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { useCreditList } from "@/features/credit/queries";
import { balanceText, customerOutstandingHref } from "@/features/party/utils";
import { useCustomerOutstanding } from "@/features/party/queries";
import { usePermissions } from "@/hooks/usePermissions";

const OUTSTANDING_VIEW = "party.outstanding.view";
const SHOWN = 8;

const COLUMNS: TableColumn<CustomerOutstandingInvoice>[] = [
  { key: "docNo", header: "Invoice no.", cell: (r) => <span className="font-mono">{r.docNo}</span> },
  { key: "dueDate", header: "Due date", numeric: true, cell: (r) => formatDate(r.dueDate) },
  { key: "open", header: "Open amount", numeric: true, cell: (r) => <span className="font-medium text-ink">{formatMoney(r.openAmount)}</span> },
  { key: "late", header: "Days overdue", numeric: true, cell: (r) => ((r.daysOverdue ?? 0) > 0 ? String(r.daysOverdue) : "Not due") },
  { key: "bucket", header: "Age", cell: (r) => r.bucketLabel },
];

/**
 * The collection side of /finance/receipts?type=collection (ACC-01 / ACC-09): for the chosen customer, what they owe, by age, and the oldest open
 * invoices, ready for "Record receipt" (the dialog fills the invoices oldest first, or you pick them); with no customer chosen, the customers who are
 * overdue, each one click from their collection view. Reads the outstanding and credit-limit APIs; shown only to those who may see them.
 */
export function CollectionPanel({ customerId, onPick }: { customerId: string; onPick: (id: string) => void }) {
  const permissions = usePermissions();
  const allowed = !permissions.isPending && permissions.has(OUTSTANDING_VIEW);
  const owed = useCustomerOutstanding(allowed ? customerId : "", {}, 0);
  const overdue = useCreditList({ status: "OVERDUE" }, 0);
  if (customerId) {
    if (!allowed) return null;
    if (owed.isError) {
      return <Callout tone="warning">{isApiError(owed.error) && owed.error.status === 403 ? "You can't see this customer's outstanding." : "Couldn't load what this customer owes."}</Callout>;
    }
    const d = owed.data;
    const t = d?.totals;
    return (
      <Card className="flex flex-col gap-3 p-4" data-testid="collection-panel">
        <div className="flex flex-wrap items-baseline justify-between gap-2">
          <h2 className="text-[14px] font-semibold text-ink">What this customer owes</h2>
          <Link href={customerOutstandingHref(customerId)} className="text-[13px] text-ink-2 underline hover:text-ink" data-testid="collection-full-link">Full outstanding</Link>
        </div>
        {t && (
          <dl className="grid grid-cols-2 gap-3 md:grid-cols-4" data-testid="collection-figures">
            <div><dt className="text-[12px] text-ink-3">Outstanding</dt><dd className="text-[16px] font-semibold tabular-nums text-ink">{balanceText(t.outstanding, t.outstandingSide)}</dd></div>
            <div><dt className="text-[12px] text-ink-3">Overdue</dt><dd className="text-[16px] font-semibold tabular-nums text-ink">{formatMoney(t.overdue)}</dd></div>
            <div><dt className="text-[12px] text-ink-3">Not yet due</dt><dd className="text-[16px] font-semibold tabular-nums text-ink">{formatMoney(t.notYetDue)}</dd></div>
            <div><dt className="text-[12px] text-ink-3">Open invoices</dt><dd className="text-[16px] font-semibold tabular-nums text-ink">{d?.totalItems ?? 0}</dd></div>
          </dl>
        )}
        {d?.ageing && (
          <dl className="grid grid-cols-2 gap-3 md:grid-cols-5" data-testid="collection-ageing">
            {(d.ageing.buckets ?? []).map((b) => (
              <div key={b.label}><dt className="text-[12px] text-ink-3">{b.label}</dt><dd className="text-[14px] font-medium tabular-nums text-ink">{formatMoney(b.amount)}</dd></div>
            ))}
          </dl>
        )}
        <DataTable label="Oldest open invoices" rows={(d?.invoices ?? []).slice(0, SHOWN)} getKey={(r) => r.docId ?? r.docNo ?? ""} columns={COLUMNS} loading={owed.isPending} emptyTitle="Nothing is outstanding for this customer." data-testid="collection-invoices" />
        <p className="text-[12px] text-ink-3">Reminders go out by the rules set on the customer (days before and after the due date, by SMS, email, WhatsApp or in the app); they are never sent from here by hand.</p>
      </Card>
    );
  }
  const rows = overdue.data?.items ?? [];
  if (overdue.isError || (!overdue.isPending && rows.length === 0)) return null;
  return (
    <Card className="flex flex-col gap-2 p-4" data-testid="collection-overdue">
      <h2 className="text-[14px] font-semibold text-ink">Customers with overdue bills</h2>
      <ul className="flex flex-col divide-y divide-hairline">
        {rows.slice(0, SHOWN).map((r) => (
          <li key={r.id} className="flex items-center justify-between gap-3 py-1.5">
            <span className="min-w-0 truncate text-[13.5px] text-ink">{r.name}</span>
            <span className="flex items-center gap-3">
              <span className="text-[13px] tabular-nums text-ink-2">{formatMoney(r.outstanding)}</span>
              <Button variant="outline" size="sm" onClick={() => onPick(r.id ?? "")} data-testid="collection-pick">Collect</Button>
            </span>
          </li>
        ))}
      </ul>
    </Card>
  );
}
