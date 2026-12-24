"use client";

import type { CustomerClaimSummary } from "@marunthagam/api-client";
import { Button, DataTable, EmptyState, Skeleton, formatDate, formatMoney, type TableColumn, StatusText } from "@marunthagam/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { customerClaimStatus } from "../customerClaimUtils";

type Props = {
  rows: CustomerClaimSummary[];
  loading: boolean;
  filtered: boolean;
  showBranch: boolean;
  onOpen: (row: CustomerClaimSummary) => void;
};

/** The claims as a table from 768 px (the number opens the drawer) and as cards below that. */
export function CustomerClaimsList({ rows, loading, filtered, showBranch, onOpen }: Props) {
  const wide = useMediaQuery("(min-width: 768px)");
  const empty = filtered ? "No claims match." : "No customer claims yet.";

  const open = (r: CustomerClaimSummary) => (
    <Button variant="link" onClick={() => onOpen(r)} className="font-mono text-[13px] font-medium text-ink" data-testid="ccl-open" aria-label={`Open ${r.docNo}`}>
      {r.docNo}
    </Button>
  );
  const badge = (r: CustomerClaimSummary) => {
    const s = customerClaimStatus(r.status);
    return <StatusText tint={s.tint}>{s.label}</StatusText>;
  };

  if (!wide) {
    if (loading) return <Skeleton className="h-48" />;
    if (rows.length === 0) return <EmptyState title={empty} />;
    return (
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="ccl-list">
        {rows.map((r) => (
          <li key={r.id} className="flex flex-col gap-1 px-4 py-3" data-testid="ccl-row">
            <span className="flex flex-wrap items-center gap-2">
              {open(r)}
              {badge(r)}
              <span className="ml-auto font-mono text-[13px] tabular-nums">{formatMoney(r.claimedTotal)}</span>
            </span>
            <span className="text-[13.5px] text-ink">{r.customerName}</span>
            <span className="text-[12.5px] text-ink-3">
              {[formatDate(r.docDate), r.claimTypeLabel, r.invoiceRef ? `Bill ${r.invoiceRef}` : null, r.creditAmount ? `Credit ${formatMoney(r.creditAmount)}` : null, showBranch ? r.branchName : null, `${r.lineCount} ${r.lineCount === 1 ? "line" : "lines"}`].filter(Boolean).join(" · ")}
            </span>
          </li>
        ))}
      </ul>
    );
  }

  const columns: TableColumn<CustomerClaimSummary>[] = [
    { key: "docNo", header: "Claim no.", cell: open },
    { key: "date", header: "Date", cell: (r) => formatDate(r.docDate) },
    { key: "customer", header: "Customer", cell: (r) => r.customerName },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: CustomerClaimSummary) => r.branchName }] : []),
    { key: "type", header: "For", cell: (r) => r.claimTypeLabel },
    { key: "bill", header: "Bill", cell: (r) => r.invoiceRef ?? <span className="text-ink-4">—</span> },
    { key: "claimed", header: "Claimed", numeric: true, cell: (r) => formatMoney(r.claimedTotal) },
    { key: "credit", header: "Credit given", numeric: true, cell: (r) => (r.creditAmount ? formatMoney(r.creditAmount) : <span className="text-ink-4">—</span>) },
    { key: "status", header: "Status", cell: badge },
  ];

  return <DataTable label="Customer claims" rows={rows} getKey={(r) => r.id ?? ""} columns={columns} loading={loading} emptyTitle={empty} data-testid="ccl-table" />;
}
