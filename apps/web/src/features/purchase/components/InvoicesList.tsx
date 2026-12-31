"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import type { PurchaseInvoiceSummary } from "@marunthagam/api-client";
import { DataTable, EmptyState, Skeleton, formatDate, formatMoney, type TableColumn, StatusText } from "@marunthagam/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { invoiceStatus } from "../utils";

const href = (r: PurchaseInvoiceSummary) => `/purchase/invoices/new/?id=${r.id}`;

type Props = { rows: PurchaseInvoiceSummary[]; loading: boolean; filtered: boolean; showBranch: boolean };

/** The invoices as a table from 768 px and as two-line cards below that. Our number opens the invoice; amounts are printed from the API's decimal text. */
export function InvoicesList({ rows, loading, filtered, showBranch }: Props) {
  const router = useRouter();
  const wide = useMediaQuery("(min-width: 768px)");
  const empty = filtered ? "No purchase invoices match." : "No purchase invoices have been entered yet.";

  const badge = (r: PurchaseInvoiceSummary) => {
    const s = invoiceStatus(r.status);
    return <StatusText tint={s.tint}>{s.label}</StatusText>;
  };
  const docNo = (r: PurchaseInvoiceSummary) => (
    <Link href={href(r)} onClick={(e) => e.stopPropagation()} onKeyDown={(e) => e.stopPropagation()} className="font-mono text-[13px] font-medium text-ink underline underline-offset-2">
      {r.docNo}
    </Link>
  );
  const theirs = (r: PurchaseInvoiceSummary) => (r.supplierInvoiceNo ? `${r.supplierInvoiceNo}${r.supplierInvoiceDate ? `, ${formatDate(r.supplierInvoiceDate)}` : ""}` : "");

  if (!wide) {
    if (loading) return <Skeleton className="h-48" />;
    if (rows.length === 0) return <EmptyState title={empty} />;
    return (
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="pi-list">
        {rows.map((r) => (
          <li key={r.id} className="flex flex-col gap-1 px-4 py-3" data-testid="pi-row">
            <span className="flex flex-wrap items-center gap-2">
              {docNo(r)}
              {badge(r)}
              <span className="ml-auto font-mono text-[13px] tabular-nums">{formatMoney(r.grandTotal)}</span>
            </span>
            <span className="text-[13.5px] text-ink">{r.supplierName}</span>
            <span className="text-[12.5px] text-ink-3">
              {[formatDate(r.docDate), showBranch ? r.branchName : null, theirs(r) ? `their invoice ${theirs(r)}` : null].filter(Boolean).join(" · ")}
            </span>
            <span className="text-[12.5px] text-ink-3">
              Taxable {formatMoney(r.taxableTotal)} · Tax {formatMoney(r.taxTotal)}
            </span>
          </li>
        ))}
      </ul>
    );
  }

  const columns: TableColumn<PurchaseInvoiceSummary>[] = [
    { key: "docNo", header: "Purchase no.", cell: docNo },
    { key: "theirNo", header: "Supplier invoice", cell: (r) => (r.supplierInvoiceNo ? <span className="font-mono text-[13px]">{r.supplierInvoiceNo}</span> : <span className="text-ink-4">Not set</span>) },
    { key: "billDate", header: "Bill date", cell: (r) => (r.supplierInvoiceDate ? formatDate(r.supplierInvoiceDate) : <span className="text-ink-4">Not set</span>) },
    { key: "supplier", header: "Supplier", cell: (r) => r.supplierName },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: PurchaseInvoiceSummary) => r.branchName }] : []),
    { key: "date", header: "Entered on", cell: (r) => formatDate(r.docDate) },
    { key: "taxable", header: "Taxable", numeric: true, cell: (r) => formatMoney(r.taxableTotal) },
    { key: "tax", header: "GST", numeric: true, cell: (r) => formatMoney(r.taxTotal) },
    { key: "total", header: "Bill total", numeric: true, cell: (r) => <span className="font-medium">{formatMoney(r.grandTotal)}</span> },
    { key: "status", header: "Status", cell: badge },
  ];

  return <DataTable label="Purchase invoices" rows={rows} getKey={(r) => r.id ?? ""} columns={columns} onRowClick={(r) => router.push(href(r))} loading={loading} emptyTitle={empty} data-testid="pi-table" />;
}
