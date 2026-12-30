"use client";

import Link from "next/link";
import type { SalesInvoiceSummary } from "@marunthagam/api-client";
import { DataTable, EmptyState, Skeleton, formatDate, formatMoney, type TableColumn, StatusText } from "@marunthagam/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { SALES_INVOICE_EMPTY, SALES_INVOICE_EMPTY_FILTERED, WHOLESALE_INVOICE_EMPTY, customerLabel, linesText, salesInvoiceHref, salesInvoiceStatus, wholesaleInvoiceHref } from "../utils";

type Props = { rows: SalesInvoiceSummary[]; loading: boolean; filtered: boolean; showBranch: boolean; wholesale?: boolean };

/** The invoices as a table from 768 px and as cards below that. Read only: amounts are printed from the API's decimal text, the status is a word. */
export function SalesInvoiceList({ rows, loading, filtered, showBranch, wholesale = false }: Props) {
  const wide = useMediaQuery("(min-width: 768px)");
  const empty = filtered ? SALES_INVOICE_EMPTY_FILTERED : wholesale ? WHOLESALE_INVOICE_EMPTY : SALES_INVOICE_EMPTY;
  const href = wholesale ? wholesaleInvoiceHref : salesInvoiceHref;

  const badge = (r: SalesInvoiceSummary) => {
    const s = salesInvoiceStatus(r.status);
    return <StatusText tint={s.tint}>{s.label}</StatusText>;
  };
  // The number opens the invoice (/sales/invoices/detail?id=, or the wholesale page of it); a row without an id can't be opened, so it stays plain text.
  const docNo = (r: SalesInvoiceSummary) =>
    r.id ? (
      <Link href={href(r.id)} className="font-mono text-[13px] font-medium text-ink underline underline-offset-2 hover:text-ink-2" aria-label={`Open invoice ${r.docNo}`} data-testid="si-open">
        {r.docNo}
      </Link>
    ) : (
      <span className="font-mono text-[13px] font-medium text-ink">{r.docNo}</span>
    );
  const customer = (r: SalesInvoiceSummary) => (
    <span className="flex min-w-0 flex-col">
      <span className={r.customerName ? "truncate text-ink" : "truncate text-ink-3"}>{customerLabel(r.customerName)}</span>
      {r.customerGstin ? <span className="font-mono text-[12px] text-ink-3">{r.customerGstin}</span> : null}
    </span>
  );

  if (!wide) {
    if (loading) return <Skeleton className="h-48" />;
    if (rows.length === 0) return <EmptyState title={empty} />;
    return (
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="si-list">
        {rows.map((r) => (
          <li key={r.id} className="flex flex-col gap-1 px-4 py-3" data-testid="si-row">
            <span className="flex flex-wrap items-center gap-2">
              {docNo(r)}
              {badge(r)}
              <span className="ml-auto font-mono text-[13px] tabular-nums">{formatMoney(r.net)}</span>
            </span>
            <span className="text-[13.5px]">{customer(r)}</span>
            <span className="text-[12.5px] text-ink-3">{[formatDate(r.docDate), showBranch ? r.branchName : null, linesText(r.lineCount)].filter(Boolean).join(" · ")}</span>
          </li>
        ))}
      </ul>
    );
  }

  const columns: TableColumn<SalesInvoiceSummary>[] = [
    { key: "docNo", header: "Invoice no.", cell: docNo },
    { key: "date", header: "Date", cell: (r) => formatDate(r.docDate) },
    { key: "customer", header: "Customer", cell: customer },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: SalesInvoiceSummary) => r.branchName }] : []),
    { key: "lines", header: "Lines", numeric: true, cell: (r) => String(r.lineCount ?? 0) },
    { key: "net", header: "Net", numeric: true, cell: (r) => formatMoney(r.net) },
    { key: "status", header: "Status", cell: badge },
  ];

  return <DataTable label={wholesale ? "Wholesale invoices" : "Sales invoices"} rows={rows} getKey={(r) => r.id ?? ""} columns={columns} loading={loading} emptyTitle={empty} data-testid="si-table" />;
}

