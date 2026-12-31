"use client";

import type { PurchaseReturnSummary } from "@marunthagam/api-client";
import { Button, DataTable, EmptyState, Skeleton, formatDate, formatMoney, type TableColumn, StatusText } from "@marunthagam/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { returnStatus } from "../utils";

type Props = {
  rows: PurchaseReturnSummary[];
  loading: boolean;
  filtered: boolean;
  showBranch: boolean;
  onOpen: (row: PurchaseReturnSummary) => void;
};

/** The returns as a table from 768 px (the number opens the drawer) and as cards below that. */
export function ReturnsList({ rows, loading, filtered, showBranch, onOpen }: Props) {
  const wide = useMediaQuery("(min-width: 768px)");
  const empty = filtered ? "No returns match." : "No returns to suppliers yet.";

  const open = (r: PurchaseReturnSummary) => (
    <Button variant="link" onClick={() => onOpen(r)} className="font-mono text-[13px] font-medium text-ink" data-testid="ret-open" aria-label={`Open ${r.docNo}`}>
      {r.docNo}
    </Button>
  );
  const badge = (r: PurchaseReturnSummary) => {
    const s = returnStatus(r.status);
    return <StatusText tint={s.tint}>{s.label}</StatusText>;
  };

  if (!wide) {
    if (loading) return <Skeleton className="h-48" />;
    if (rows.length === 0) return <EmptyState title={empty} />;
    return (
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="ret-list">
        {rows.map((r) => (
          <li key={r.id} className="flex flex-col gap-1 px-4 py-3" data-testid="ret-row">
            <span className="flex flex-wrap items-center gap-2">
              {open(r)}
              {badge(r)}
              <span className="ml-auto font-mono text-[13px] tabular-nums">{formatMoney(r.grandTotal)}</span>
            </span>
            <span className="text-[13.5px] text-ink">{r.supplierName}</span>
            <span className="text-[12.5px] text-ink-3">
              {[formatDate(r.docDate), r.reasonLabel, showBranch ? r.branchName : null, `${r.lineCount} ${r.lineCount === 1 ? "line" : "lines"}`].filter(Boolean).join(" · ")}
            </span>
          </li>
        ))}
      </ul>
    );
  }

  const columns: TableColumn<PurchaseReturnSummary>[] = [
    { key: "docNo", header: "Return no.", cell: open },
    { key: "date", header: "Date", cell: (r) => formatDate(r.docDate) },
    { key: "supplier", header: "Supplier", cell: (r) => r.supplierName },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: PurchaseReturnSummary) => r.branchName }] : []),
    { key: "invoice", header: "Against invoice", cell: (r) => (r.invoiceDocNo ? <span className="font-mono text-[13px]">{r.invoiceDocNo}</span> : <span className="text-ink-4">None</span>) },
    { key: "reason", header: "Reason", cell: (r) => r.reasonLabel },
    { key: "lines", header: "Lines", numeric: true, cell: (r) => r.lineCount },
    { key: "total", header: "Total", numeric: true, cell: (r) => formatMoney(r.grandTotal) },
    { key: "status", header: "Status", cell: badge },
  ];

  return <DataTable label="Purchase returns" rows={rows} getKey={(r) => r.id ?? ""} columns={columns} loading={loading} emptyTitle={empty} data-testid="ret-table" />;
}
