"use client";

import type { GoodsReceiptSummary } from "@marunthagam/api-client";
import { Button, DataTable, EmptyState, Skeleton, formatDate, type TableColumn, StatusText } from "@marunthagam/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { canCancelGrn, canInvoiceGrn, grnStatus, showQty } from "../grnUtils";

type Props = {
  rows: GoodsReceiptSummary[];
  loading: boolean;
  filtered: boolean;
  showBranch: boolean;
  canManage: boolean;
  canInvoice: boolean;
  onInvoice: (row: GoodsReceiptSummary) => void;
  onOpen: (row: GoodsReceiptSummary) => void;
  onCancel: (row: GoodsReceiptSummary) => void;
};

/** The notes as a table from 768 px (the number opens the drawer) and as three-line cards below that. Same actions in both. */
export function GrnList({ rows, loading, filtered, showBranch, canManage, canInvoice, onInvoice, onOpen, onCancel }: Props) {
  const wide = useMediaQuery("(min-width: 768px)");
  const empty = filtered ? "No goods received notes match." : "No goods received notes yet.";

  const actions = (r: GoodsReceiptSummary) =>
    (canInvoice && canInvoiceGrn(r.status)) || (canManage && canCancelGrn(r.status)) ? (
      <span className="flex justify-end gap-1">
        {canInvoice && canInvoiceGrn(r.status) && (
          <Button variant="outline" size="sm" onClick={() => onInvoice(r)} aria-label={`Create invoice from ${r.docNo}`} data-testid="grn-invoice">
            Create invoice
          </Button>
        )}
        {canManage && canCancelGrn(r.status) && (
          <Button variant="ghost" size="sm" onClick={() => onCancel(r)} aria-label={`Cancel ${r.docNo}`} data-testid="grn-cancel">
            Cancel
          </Button>
        )}
      </span>
    ) : null;

  const open = (r: GoodsReceiptSummary) => (
    <Button variant="link" onClick={() => onOpen(r)} className="font-mono text-[13px] font-medium text-ink" data-testid="grn-open" aria-label={`Open ${r.docNo}`}>
      {r.docNo}
    </Button>
  );
  const badge = (r: GoodsReceiptSummary) => {
    const s = grnStatus(r.status);
    return <StatusText tint={s.tint}>{s.label}</StatusText>;
  };

  if (!wide) {
    if (loading) return <Skeleton className="h-48" />;
    if (rows.length === 0) return <EmptyState title={empty} />;
    return (
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="grn-list">
        {rows.map((r) => (
          <li key={r.id} className="flex flex-col gap-1 px-4 py-3" data-testid="grn-row">
            <span className="flex flex-wrap items-center gap-2">
              {open(r)}
              {badge(r)}
              <span className="ml-auto text-[12.5px] text-ink-3">{formatDate(r.docDate)}</span>
            </span>
            <span className="text-[13.5px] text-ink">{r.supplierName}</span>
            <span className="text-[12.5px] text-ink-3">
              {[r.challanNo ? `Challan ${r.challanNo}` : null, showBranch ? r.branchName : null, `${r.lineCount} ${r.lineCount === 1 ? "line" : "lines"}`, `received ${showQty(r.receivedQty)}`, `damaged ${showQty(r.damagedQty)}`].filter(Boolean).join(" · ")}
            </span>
            {actions(r)}
          </li>
        ))}
      </ul>
    );
  }

  const columns: TableColumn<GoodsReceiptSummary>[] = [
    { key: "docNo", header: "Note no.", cell: open },
    { key: "date", header: "Date", cell: (r) => formatDate(r.docDate) },
    { key: "supplier", header: "Supplier", cell: (r) => r.supplierName },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: GoodsReceiptSummary) => r.branchName }] : []),
    { key: "challan", header: "Challan no.", cell: (r) => r.challanNo || <span className="text-ink-4">Not given</span> },
    { key: "lines", header: "Lines", numeric: true, cell: (r) => r.lineCount },
    { key: "received", header: "Received", numeric: true, cell: (r) => showQty(r.receivedQty) },
    { key: "damaged", header: "Damaged", numeric: true, cell: (r) => showQty(r.damagedQty) },
    { key: "status", header: "Status", cell: badge },
  ];
  if (canManage || canInvoice) columns.push({ key: "actions", header: <span className="sr-only">Actions</span>, cell: (r) => actions(r) });

  return <DataTable label="Goods received notes" rows={rows} getKey={(r) => r.id ?? ""} columns={columns} loading={loading} emptyTitle={empty} data-testid="grn-table" />;
}
