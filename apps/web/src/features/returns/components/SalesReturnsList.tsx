"use client";

import type { SalesReturnSummary } from "@marunthagam/api-client";
import Link from "next/link";
import { Button, DataTable, EmptyState, Skeleton, formatDate, formatMoney, type TableColumn, StatusText } from "@marunthagam/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { returnStatus } from "../utils";
import { NO_BILL, SALES_RETURN_EMPTY, SALES_RETURN_EMPTY_FILTERED, customerLabel, linesText, salesReturnHref } from "../salesReturnUtils";

type Props = {
  rows: SalesReturnSummary[];
  loading: boolean;
  filtered: boolean;
  showBranch: boolean;
  onOpen: (row: SalesReturnSummary) => void;
};

/**
 * The sales returns as a table from 768 px (the number opens the details page, "Quick look" the drawer) and as cards below that. Read only: amounts are
 * printed from the API's decimal text, the status is a word, a walk-in reads "Walk-in customer". The invoice number is plain
 * text: there is no invoice details page yet to link to.
 */
export function SalesReturnsList({ rows, loading, filtered, showBranch, onOpen }: Props) {
  const wide = useMediaQuery("(min-width: 768px)");
  const empty = filtered ? SALES_RETURN_EMPTY_FILTERED : SALES_RETURN_EMPTY;

  // The number goes to the full page; "Quick look" keeps the side drawer.
  const quick = (r: SalesReturnSummary) => (
    <Button variant="link" onClick={() => onOpen(r)} className="text-[12.5px] text-ink-3" data-testid="sr-open" aria-label={`Quick look at ${r.returnNo}`}>
      Quick look
    </Button>
  );
  const full = (r: SalesReturnSummary) => (
    <Link href={salesReturnHref(r.id ?? "")} className="font-mono text-[13px] font-medium text-ink underline-offset-2 hover:underline" data-testid="sr-open-page" aria-label={`Open ${r.returnNo} on its own page`}>
      {r.returnNo}
    </Link>
  );
  const badge = (r: SalesReturnSummary) => {
    const s = returnStatus(r.status);
    return <StatusText tint={s.tint}>{s.label}</StatusText>;
  };
  const customer = (r: SalesReturnSummary) => <span className={r.customerName ? "truncate text-ink" : "truncate text-ink-3"}>{customerLabel(r.customerName)}</span>;

  if (!wide) {
    if (loading) return <Skeleton className="h-48" />;
    if (rows.length === 0) return <EmptyState title={empty} />;
    return (
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="sr-list">
        {rows.map((r) => (
          <li key={r.id} className="flex flex-col gap-1 px-4 py-3" data-testid="sr-row">
            <span className="flex flex-wrap items-center gap-2">
              {full(r)}
              {quick(r)}
              {badge(r)}
              <span className="ml-auto font-mono text-[13px] tabular-nums">{formatMoney(r.net)}</span>
            </span>
            <span className="text-[13.5px]">{customer(r)}</span>
            <span className="text-[12.5px] text-ink-3">
              {[formatDate(r.returnDate), r.reasonLabel, r.salesInvoiceNo ? `Invoice ${r.salesInvoiceNo}` : null, showBranch ? r.branchName : null, linesText(r.lineCount)].filter(Boolean).join(" · ")}
            </span>
          </li>
        ))}
      </ul>
    );
  }

  const columns: TableColumn<SalesReturnSummary>[] = [
    { key: "returnNo", header: "Return no.", cell: (r) => <span className="flex items-center gap-2">{full(r)}{quick(r)}</span> },
    { key: "date", header: "Date", cell: (r) => formatDate(r.returnDate) },
    { key: "customer", header: "Customer", cell: customer },
    { key: "invoice", header: "Against invoice", cell: (r) => (r.salesInvoiceNo ? <span className="font-mono text-[13px]">{r.salesInvoiceNo}</span> : <span className="text-ink-4">{r.noBill ? NO_BILL : "None"}</span>) },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: SalesReturnSummary) => r.branchName }] : []),
    { key: "reason", header: "Reason", cell: (r) => r.reasonLabel },
    { key: "lines", header: "Lines", numeric: true, cell: (r) => String(r.lineCount ?? 0) },
    { key: "net", header: "Net", numeric: true, cell: (r) => formatMoney(r.net) },
    { key: "status", header: "Status", cell: badge },
  ];

  return <DataTable label="Sales returns" rows={rows} getKey={(r) => r.id ?? ""} columns={columns} loading={loading} emptyTitle={empty} data-testid="sr-table" />;
}
