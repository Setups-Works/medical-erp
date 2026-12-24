"use client";

import type { DebitNoteSummary } from "@marunthagam/api-client";
import { Button, DataTable, EmptyState, Skeleton, formatDate, formatMoney, type TableColumn, StatusText } from "@marunthagam/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { returnStatus } from "../utils";

type Props = { rows: DebitNoteSummary[]; loading: boolean; filtered: boolean; onOpen: (row: DebitNoteSummary) => void };

/** The debit notes as a table from 768 px (the number opens the drawer) and as cards below that. */
export function DebitNotesList({ rows, loading, filtered, onOpen }: Props) {
  const wide = useMediaQuery("(min-width: 768px)");
  const empty = filtered ? "No debit notes match." : "No debit notes yet.";
  const showBranch = new Set(rows.map((r) => r.branchName)).size > 1;

  const open = (r: DebitNoteSummary) => (
    <Button variant="link" onClick={() => onOpen(r)} className="font-mono text-[13px] font-medium text-ink" aria-label={`Open ${r.docNo}`}>
      {r.docNo}
    </Button>
  );
  const badge = (r: DebitNoteSummary) => {
    const s = returnStatus(r.status);
    return <StatusText tint={s.tint}>{s.label}</StatusText>;
  };

  if (!wide) {
    if (loading) return <Skeleton className="h-48" />;
    if (rows.length === 0) return <EmptyState title={empty} />;
    return (
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="dn-list">
        {rows.map((r) => (
          <li key={r.id} className="flex flex-col gap-1 px-4 py-3">
            <span className="flex flex-wrap items-center gap-2">
              {open(r)}
              {badge(r)}
              <span className="ml-auto font-mono text-[13px] tabular-nums">{formatMoney(r.grandTotal)}</span>
            </span>
            <span className="text-[13.5px] text-ink">{r.supplierName}</span>
            <span className="text-[12.5px] text-ink-3">{[formatDate(r.docDate), r.returnDocNo, showBranch ? r.branchName : null].filter(Boolean).join(" · ")}</span>
          </li>
        ))}
      </ul>
    );
  }

  const columns: TableColumn<DebitNoteSummary>[] = [
    { key: "docNo", header: "Debit note no.", cell: open },
    { key: "date", header: "Date", cell: (r) => formatDate(r.docDate) },
    { key: "supplier", header: "Supplier", cell: (r) => r.supplierName },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: DebitNoteSummary) => r.branchName }] : []),
    { key: "return", header: "Purchase return", cell: (r) => (r.returnDocNo ? <span className="font-mono text-[13px]">{r.returnDocNo}</span> : <span className="text-ink-4">None</span>) },
    { key: "total", header: "Total", numeric: true, cell: (r) => formatMoney(r.grandTotal) },
    { key: "status", header: "Status", cell: badge },
  ];

  return <DataTable label="Debit notes" rows={rows} getKey={(r) => r.id ?? ""} columns={columns} loading={loading} emptyTitle={empty} data-testid="dn-table" />;
}
