"use client";

import type { HeldBillSummary } from "@marunthagam/api-client";
import { Button, DataTable, EmptyState, Skeleton, type TableColumn, StatusText } from "@marunthagam/ui";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { HELD_EMPTY, billName, customerName, exactTime, heldStatus, relativeTime } from "../heldUtils";

type Props = {
  rows: HeldBillSummary[];
  loading: boolean;
  filtered: boolean;
  showBranch: boolean;
  onOpen: (row: HeldBillSummary) => void;
};

/** The held bills as a table from 768 px (the bill name opens the drawer) and as cards below that. */
export function HeldBillsList({ rows, loading, filtered, showBranch, onOpen }: Props) {
  const wide = useMediaQuery("(min-width: 768px)");
  const empty = filtered ? "No suspended bills match." : HELD_EMPTY;

  const open = (r: HeldBillSummary) => (
    <Button variant="link" onClick={() => onOpen(r)} className="text-left text-[13.5px] font-medium text-ink" data-testid="hld-open" aria-label={`Open ${billName(r.label)}`}>
      {billName(r.label)}
    </Button>
  );
  const badge = (r: HeldBillSummary) => {
    const s = heldStatus(r.status);
    return <StatusText tint={s.tint}>{s.label}</StatusText>;
  };
  const held = (r: HeldBillSummary) => (
    <span className="flex flex-col">
      <span>{relativeTime(r.heldAt)}</span>
      <span className="font-mono text-[12px] whitespace-nowrap text-ink-3">{exactTime(r.heldAt)}</span>
    </span>
  );

  if (!wide) {
    if (loading) return <Skeleton className="h-48" />;
    if (rows.length === 0) return <EmptyState title={empty} />;
    return (
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="hld-list">
        {rows.map((r) => (
          <li key={r.id} className="flex flex-col gap-1 px-4 py-3" data-testid="hld-row">
            <span className="flex flex-wrap items-center gap-2">
              {open(r)}
              {badge(r)}
            </span>
            <span className="text-[13.5px] text-ink">{customerName(r.customerName)}</span>
            <span className="text-[12.5px] text-ink-3">
              {[`${r.lineCount} ${r.lineCount === 1 ? "medicine" : "medicines"}`, `Qty ${r.qtyTotal}`, showBranch ? r.branchName : null, r.heldByName].filter(Boolean).join(" · ")}
            </span>
            <span className="text-[12.5px] text-ink-3">
              {relativeTime(r.heldAt)} · <span className="font-mono">{exactTime(r.heldAt)}</span>
            </span>
          </li>
        ))}
      </ul>
    );
  }

  const columns: TableColumn<HeldBillSummary>[] = [
    { key: "bill", header: "Bill", cell: open },
    { key: "customer", header: "Customer", cell: (r) => <span className={r.customerName ? undefined : "text-ink-3"}>{customerName(r.customerName)}</span> },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: HeldBillSummary) => r.branchName }] : []),
    { key: "heldBy", header: "Held by", cell: (r) => r.heldByName },
    { key: "heldAt", header: "Held", cell: held },
    { key: "lines", header: "Lines", numeric: true, cell: (r) => r.lineCount },
    { key: "qty", header: "Quantity", numeric: true, cell: (r) => r.qtyTotal },
    { key: "status", header: "Status", cell: badge },
  ];

  return <DataTable label="Suspended bills" rows={rows} getKey={(r) => r.id ?? ""} columns={columns} loading={loading} emptyTitle={empty} data-testid="hld-table" />;
}
