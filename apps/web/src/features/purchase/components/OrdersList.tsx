"use client";

import Link from "next/link";
import type { PurchaseOrderSummary } from "@marunthagam/api-client";
import { Button, DataTable, EmptyState, Skeleton, formatDate, formatMoney, type TableColumn, StatusText } from "@marunthagam/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { canCancel, canEdit, canIssue, editOrderHref, orderHref, orderStatus } from "../utils";

type Props = {
  rows: PurchaseOrderSummary[];
  loading: boolean;
  filtered: boolean;
  showBranch: boolean;
  canManage: boolean;
  onOpen: (row: PurchaseOrderSummary) => void;
  onIssue: (row: PurchaseOrderSummary) => void;
  onCancel: (row: PurchaseOrderSummary) => void;
};

/** The orders as a table from 768 px (order number opens the drawer) and as two-line cards below that. Same actions in both. */
export function OrdersList({ rows, loading, filtered, showBranch, canManage, onOpen, onIssue, onCancel }: Props) {
  const wide = useMediaQuery("(min-width: 768px)");
  const empty = filtered ? "No purchase orders match." : "No purchase orders yet.";

  const actions = (r: PurchaseOrderSummary) =>
    canManage && (canIssue(r.status) || canCancel(r.status)) ? (
      <span className="flex justify-end gap-1">
        {canEdit(r.status) && r.id && (
          <Link href={editOrderHref(r.id)} className="inline-flex h-8 items-center rounded-ctl px-2.5 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" aria-label={`Edit ${r.docNo}`} data-testid="po-edit">
            Edit
          </Link>
        )}
        {canIssue(r.status) && (
          <Button variant="ghost" size="sm" onClick={() => onIssue(r)} aria-label={`Issue ${r.docNo}`} data-testid="po-issue">
            Issue
          </Button>
        )}
        {canCancel(r.status) && (
          <Button variant="ghost" size="sm" onClick={() => onCancel(r)} aria-label={`Cancel ${r.docNo}`} data-testid="po-cancel">
            Cancel
          </Button>
        )}
      </span>
    ) : null;

  // The number opens the quick drawer; "Page" beside it goes to the full order page (PUR-13).
  const open = (r: PurchaseOrderSummary) => (
    <span className="inline-flex items-center gap-1">
      <Button variant="link" onClick={() => onOpen(r)} className="font-mono text-[13px] font-medium text-ink" data-testid="po-open" aria-label={`Open ${r.docNo}`}>
        {r.docNo}
      </Button>
      {r.id && (
        <Link href={orderHref(r.id)} className="inline-flex h-6 items-center rounded-ctl px-1.5 text-[12.5px] text-ink-3 underline hover:text-ink pointer-coarse:h-9" aria-label={`Open the page of ${r.docNo}`} data-testid="po-page-link">
          Page
        </Link>
      )}
    </span>
  );
  const badge = (r: PurchaseOrderSummary) => {
    const s = orderStatus(r.status);
    return <StatusText tint={s.tint}>{s.label}</StatusText>;
  };

  if (!wide) {
    if (loading) return <Skeleton className="h-48" />;
    if (rows.length === 0) return <EmptyState title={empty} />;
    return (
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="po-list">
        {rows.map((r) => (
          <li key={r.id} className="flex flex-col gap-1 px-4 py-3" data-testid="po-row">
            <span className="flex flex-wrap items-center gap-2">
              {open(r)}
              {badge(r)}
              <span className="ml-auto font-mono text-[13px] tabular-nums">{formatMoney(r.subtotal)}</span>
            </span>
            <span className="text-[13.5px] text-ink">{r.supplierName}</span>
            <span className="text-[12.5px] text-ink-3">
              {[formatDate(r.docDate), showBranch ? r.branchName : null, `${r.lineCount} ${r.lineCount === 1 ? "line" : "lines"}`, r.expectedDate ? `expected ${formatDate(r.expectedDate)}` : null].filter(Boolean).join(" · ")}
            </span>
            {actions(r)}
          </li>
        ))}
      </ul>
    );
  }

  const columns: TableColumn<PurchaseOrderSummary>[] = [
    { key: "docNo", header: "Order no.", cell: open },
    { key: "date", header: "Date", cell: (r) => formatDate(r.docDate) },
    { key: "supplier", header: "Supplier", cell: (r) => r.supplierName },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: PurchaseOrderSummary) => r.branchName }] : []),
    { key: "expected", header: "Expected by", cell: (r) => (r.expectedDate ? formatDate(r.expectedDate) : <span className="text-ink-4">Not set</span>) },
    { key: "lines", header: "Lines", numeric: true, cell: (r) => r.lineCount },
    { key: "subtotal", header: "Subtotal", numeric: true, cell: (r) => formatMoney(r.subtotal) },
    { key: "status", header: "Status", cell: badge },
  ];
  if (canManage) columns.push({ key: "actions", header: <span className="sr-only">Actions</span>, cell: (r) => actions(r) });

  return <DataTable label="Purchase orders" rows={rows} getKey={(r) => r.id ?? ""} columns={columns} loading={loading} emptyTitle={empty} data-testid="po-table" />;
}
