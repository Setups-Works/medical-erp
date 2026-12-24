"use client";

import type { SalesOrderSummary } from "@marunthagam/api-client";
import { Button, DataTable, EmptyState, Skeleton, formatDate, formatMoney, type TableColumn, StatusText } from "@marunthagam/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { canCancel, canConfirm, salesOrderStatus } from "../utils";

type Props = {
  rows: SalesOrderSummary[];
  loading: boolean;
  filtered: boolean;
  showBranch: boolean;
  canManage: boolean;
  onOpen: (row: SalesOrderSummary) => void;
  onConfirm: (row: SalesOrderSummary) => void;
  onCancel: (row: SalesOrderSummary) => void;
};

/** The orders as a table from 768 px (order number opens the drawer) and as two-line cards below that. Same actions in both. */
export function SalesOrdersList({ rows, loading, filtered, showBranch, canManage, onOpen, onConfirm, onCancel }: Props) {
  const wide = useMediaQuery("(min-width: 768px)");
  const empty = filtered ? "No sales orders match." : "No sales orders yet.";

  const actions = (r: SalesOrderSummary) =>
    canManage && (canConfirm(r.status) || canCancel(r.status)) ? (
      <span className="flex justify-end gap-1">
        {canConfirm(r.status) && (
          <Button variant="ghost" size="sm" onClick={() => onConfirm(r)} aria-label={`Confirm ${r.docNo}`} data-testid="so-confirm">
            Confirm
          </Button>
        )}
        {canCancel(r.status) && (
          <Button variant="ghost" size="sm" onClick={() => onCancel(r)} aria-label={`Cancel ${r.docNo}`} data-testid="so-cancel">
            Cancel
          </Button>
        )}
      </span>
    ) : null;

  const open = (r: SalesOrderSummary) => (
    <Button variant="link" onClick={() => onOpen(r)} className="font-mono text-[13px] font-medium text-ink" data-testid="so-open" aria-label={`Open ${r.docNo}`}>
      {r.docNo}
    </Button>
  );
  const badge = (r: SalesOrderSummary) => {
    const s = salesOrderStatus(r.status);
    return <StatusText tint={s.tint}>{s.label}</StatusText>;
  };

  if (!wide) {
    if (loading) return <Skeleton className="h-48" />;
    if (rows.length === 0) return <EmptyState title={empty} />;
    return (
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="so-list">
        {rows.map((r) => (
          <li key={r.id} className="flex flex-col gap-1 px-4 py-3" data-testid="so-row">
            <span className="flex flex-wrap items-center gap-2">
              {open(r)}
              {badge(r)}
              <span className="ml-auto font-mono text-[13px] tabular-nums">{formatMoney(r.subtotal)}</span>
            </span>
            <span className="text-[13.5px] text-ink">{r.customerName}</span>
            <span className="text-[12.5px] text-ink-3">
              {[formatDate(r.docDate), showBranch ? r.branchName : null, `${r.lineCount} ${r.lineCount === 1 ? "line" : "lines"}`, r.expectedDate ? `expected ${formatDate(r.expectedDate)}` : null].filter(Boolean).join(" · ")}
            </span>
            {actions(r)}
          </li>
        ))}
      </ul>
    );
  }

  const columns: TableColumn<SalesOrderSummary>[] = [
    { key: "docNo", header: "Order no.", cell: open },
    { key: "date", header: "Date", cell: (r) => formatDate(r.docDate) },
    { key: "customer", header: "Customer", cell: (r) => r.customerName },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: SalesOrderSummary) => r.branchName }] : []),
    { key: "expected", header: "Expected by", cell: (r) => (r.expectedDate ? formatDate(r.expectedDate) : <span className="text-ink-4">Not set</span>) },
    { key: "lines", header: "Lines", numeric: true, cell: (r) => r.lineCount },
    { key: "subtotal", header: "Subtotal", numeric: true, cell: (r) => formatMoney(r.subtotal) },
    { key: "status", header: "Status", cell: badge },
  ];
  if (canManage) columns.push({ key: "actions", header: <span className="sr-only">Actions</span>, cell: (r) => actions(r) });

  return <DataTable label="Sales orders" rows={rows} getKey={(r) => r.id ?? ""} columns={columns} loading={loading} emptyTitle={empty} data-testid="so-table" />;
}
