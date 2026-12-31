"use client";

import Link from "next/link";
import type { SalesInvoiceSummary } from "@marunthagam/api-client";
import { Badge, DataTable, EmptyState, Skeleton, formatDate, formatInstantInZone, formatMoney, type TableColumn, StatusText } from "@marunthagam/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { SALES_INVOICE_EMPTY, SALES_INVOICE_EMPTY_FILTERED, WHOLESALE_INVOICE_EMPTY, customerLabel, draftHref, linesText, salesInvoiceHref, salesInvoiceStatus, wholesaleInvoiceHref } from "../utils";

/** A code as the API keeps it, in words: CASH reads Cash, UPI and other short ones stay. */
const paymentText = (mode: string | undefined) => (!mode ? "—" : mode.length > 3 && mode === mode.toUpperCase() ? mode.charAt(0) + mode.slice(1).toLowerCase() : mode);

type Props = { rows: SalesInvoiceSummary[]; loading: boolean; filtered: boolean; showBranch: boolean; wholesale?: boolean; canCreate?: boolean };

/** The invoices as a table from 768 px and as cards below that. Read only: amounts are printed from the API's decimal text, the status is a word. */
export function SalesInvoiceList({ rows, loading, filtered, showBranch, wholesale = false, canCreate = false }: Props) {
  const wide = useMediaQuery("(min-width: 768px)");
  const empty = filtered ? SALES_INVOICE_EMPTY_FILTERED : wholesale ? WHOLESALE_INVOICE_EMPTY : SALES_INVOICE_EMPTY;
  const isDraft = (r: SalesInvoiceSummary) => r.status === "DRAFT";
  const isTrade = (r: SalesInvoiceSummary) => r.saleType === "WHOLESALE";
  const href = (r: SalesInvoiceSummary) => (isDraft(r) ? draftHref(r.id ?? "", r.saleType) : (wholesale ? wholesaleInvoiceHref : salesInvoiceHref)(r.id ?? ""));

  const badge = (r: SalesInvoiceSummary) => {
    const s = salesInvoiceStatus(r.status);
    return <StatusText tint={s.tint}>{s.label}</StatusText>;
  };
  // The number opens the invoice (/sales/invoices/detail?id=, or the wholesale page of it); a row without an id can't be opened, so it stays plain text.
  const docNo = (r: SalesInvoiceSummary) => {
    if (isDraft(r)) return <span className="text-[13px] text-ink-3">Not numbered yet</span>;
    return r.id ? (
      <Link href={href(r)} className="font-mono text-[13px] font-medium text-ink underline underline-offset-2 hover:text-ink-2" aria-label={`Open invoice ${r.docNo}`} data-testid="si-open">
        {r.docNo}
      </Link>
    ) : (
      <span className="font-mono text-[13px] font-medium text-ink">{r.docNo}</span>
    );
  };
  const action = (r: SalesInvoiceSummary) => {
    if (!r.id || (isDraft(r) && !canCreate)) return null;
    return (
      <Link href={href(r)} className="text-[13px] font-medium whitespace-nowrap text-ink-2 underline underline-offset-2 hover:text-ink" data-testid={isDraft(r) ? "si-edit" : "si-view"}>
        {isDraft(r) ? "Edit draft" : "View invoice"}<span className="sr-only"> {isDraft(r) ? `for ${customerLabel(r.customerName)}` : r.docNo}</span>
      </Link>
    );
  };
  const type = (r: SalesInvoiceSummary) => <Badge>{isTrade(r) ? "Wholesale" : "Retail"}</Badge>;
  const time = (r: SalesInvoiceSummary) => (r.postedAt ? formatInstantInZone(r.postedAt, "Asia/Kolkata").split(", ").pop() : undefined);
  // How it was paid; what is left on the customer's account says when it is due.
  const payment = (r: SalesInvoiceSummary) => (r.onCredit ? `Credit${r.dueDate ? ` · due ${formatDate(r.dueDate)}` : ""}` : paymentText(r.paymentMode));
  const customer = (r: SalesInvoiceSummary) => (
    <span className="flex min-w-0 flex-col">
      <span className={r.customerName ? "truncate text-ink" : "truncate text-ink-3"}>{customerLabel(r.customerName)}</span>
      {r.customerGstin ? <span className="font-mono text-[12px] text-ink-3">{r.customerGstin}{r.interState ? " · IGST" : ""}</span> : null}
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
              {!wholesale && r.saleType && type(r)}
              <span className="ml-auto font-mono text-[13px] tabular-nums">{formatMoney(r.net)}</span>
            </span>
            <span className="text-[13.5px]">{customer(r)}</span>
            <span className="text-[12.5px] text-ink-3">{[formatDate(r.docDate), showBranch ? r.branchName : null, linesText(r.lineCount), payment(r) === "—" ? null : payment(r)].filter(Boolean).join(" · ")}</span>
            {isDraft(r) && action(r)}
          </li>
        ))}
      </ul>
    );
  }

  const columns: TableColumn<SalesInvoiceSummary>[] = [
    { key: "docNo", header: "Invoice no.", cell: docNo },
    {
      key: "date",
      header: "Date",
      cell: (r) => (
        <span className="flex flex-col whitespace-nowrap">
          {formatDate(r.docDate)}
          {time(r) && <span className="text-[12px] text-ink-3">{time(r)}</span>}
        </span>
      ),
    },
    ...(wholesale ? [] : [{ key: "type", header: "Type", cell: type }]),
    { key: "customer", header: wholesale ? "Retailer" : "Customer / retailer", cell: customer },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: SalesInvoiceSummary) => r.branchName }] : []),
    { key: "lines", header: "Lines", numeric: true, cell: (r) => String(r.lineCount ?? 0) },
    { key: "taxable", header: "Taxable", numeric: true, cell: (r) => formatMoney(r.taxable) },
    { key: "tax", header: "GST", numeric: true, cell: (r) => formatMoney(r.tax) },
    { key: "net", header: "Total", numeric: true, cell: (r) => <span className="font-medium">{formatMoney(r.net)}</span> },
    { key: "payment", header: "Payment", cell: payment },
    { key: "status", header: "Status", cell: badge },
    { key: "action", header: "", cell: action },
  ];

  return <DataTable label={wholesale ? "Wholesale invoices" : "Sales invoices"} rows={rows} getKey={(r) => r.id ?? ""} columns={columns} loading={loading} emptyTitle={empty} data-testid="si-table" />;
}

