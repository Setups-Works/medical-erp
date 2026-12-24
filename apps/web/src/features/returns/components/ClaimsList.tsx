"use client";

import type { SupplierClaimSummary } from "@marunthagam/api-client";
import { Button, DataTable, EmptyState, Skeleton, formatDate, formatMoney, type TableColumn, StatusText } from "@marunthagam/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { claimStatus } from "../claimUtils";

type Props = {
  rows: SupplierClaimSummary[];
  loading: boolean;
  filtered: boolean;
  showBranch: boolean;
  onOpen: (row: SupplierClaimSummary) => void;
};

/** The claims as a table from 768 px (the number opens the drawer) and as cards below that. */
export function ClaimsList({ rows, loading, filtered, showBranch, onOpen }: Props) {
  const wide = useMediaQuery("(min-width: 768px)");
  const empty = filtered ? "No claims match." : "No supplier claims yet.";

  const open = (r: SupplierClaimSummary) => (
    <Button variant="link" onClick={() => onOpen(r)} className="font-mono text-[13px] font-medium text-ink" data-testid="clm-open" aria-label={`Open ${r.docNo}`}>
      {r.docNo}
    </Button>
  );
  const badge = (r: SupplierClaimSummary) => {
    const s = claimStatus(r.status);
    return <StatusText tint={s.tint}>{s.label}</StatusText>;
  };

  if (!wide) {
    if (loading) return <Skeleton className="h-48" />;
    if (rows.length === 0) return <EmptyState title={empty} />;
    return (
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="clm-list">
        {rows.map((r) => (
          <li key={r.id} className="flex flex-col gap-1 px-4 py-3" data-testid="clm-row">
            <span className="flex flex-wrap items-center gap-2">
              {open(r)}
              {badge(r)}
              <span className="ml-auto font-mono text-[13px] tabular-nums">{formatMoney(r.claimedTotal)}</span>
            </span>
            <span className="text-[13.5px] text-ink">{r.supplierName}</span>
            <span className="text-[12.5px] text-ink-3">
              {[formatDate(r.docDate), r.claimTypeLabel, showBranch ? r.branchName : null, `${r.lineCount} ${r.lineCount === 1 ? "batch" : "batches"}`].filter(Boolean).join(" · ")}
            </span>
          </li>
        ))}
      </ul>
    );
  }

  const columns: TableColumn<SupplierClaimSummary>[] = [
    { key: "docNo", header: "Claim no.", cell: open },
    { key: "date", header: "Date", cell: (r) => formatDate(r.docDate) },
    { key: "supplier", header: "Supplier", cell: (r) => r.supplierName },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: SupplierClaimSummary) => r.branchName }] : []),
    { key: "type", header: "For", cell: (r) => r.claimTypeLabel },
    { key: "lines", header: "Batches", numeric: true, cell: (r) => r.lineCount },
    { key: "claimed", header: "Claimed", numeric: true, cell: (r) => formatMoney(r.claimedTotal) },
    { key: "credit", header: "Credit received", numeric: true, cell: (r) => (r.creditAmount ? formatMoney(r.creditAmount) : <span className="text-ink-4">—</span>) },
    { key: "status", header: "Status", cell: badge },
  ];

  return <DataTable label="Supplier claims" rows={rows} getKey={(r) => r.id ?? ""} columns={columns} loading={loading} emptyTitle={empty} data-testid="clm-table" />;
}
