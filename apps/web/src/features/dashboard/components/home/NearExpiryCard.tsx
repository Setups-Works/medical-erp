"use client";

import { EmptyState, formatCount, formatDate } from "@marunthagam/ui";
import { useActiveBranch } from "@/features/branches/useActiveBranch";
import { useExpiry } from "@/features/inventory/queries";
import { formatQty } from "@/features/inventory/utils";
import { DashCard } from "../DashCard";
import { MiniTable } from "../MiniTable";
import { StatusText } from "../StatusText";
import { CardState } from "./CardState";

export function NearExpiryCard({ className }: { className?: string }) {
  const { branch } = useActiveBranch();
  const expiry = useExpiry({ branchId: branch?.id }, 0);
  const rows = (expiry.data?.items ?? []).slice(0, 5);
  return (
    <DashCard title="Near expiry" note={branch?.name} href="/inventory/expiry/" linkLabel="View all" className={className}>
      {!expiry.data ? (
        <CardState query={expiry} />
      ) : rows.length === 0 ? (
        <EmptyState title="Nothing is close to expiry." />
      ) : (
        <MiniTable
          label="Near expiry"
          rows={rows}
          getKey={(b) => `${b.batchId}-${b.branchId}`}
          columns={[
            { key: "item", header: "Medicine", cell: (b) => <span className="block max-w-[170px] truncate">{b.itemName}</span> },
            { key: "batch", header: "Batch", className: "font-mono text-[12.5px]", cell: (b) => b.batchNo },
            { key: "expiry", header: "Expiry", className: "tabular-nums", cell: (b) => formatDate(b.expiryDate) },
            { key: "qty", header: "Qty", right: true, cell: (b) => formatQty(b.qty) },
            { key: "days", header: "Expires in", right: true, cell: (b) => <StatusText tone={(b.daysToExpiry ?? 0) < 0 ? "crit" : "warn"}>{(b.daysToExpiry ?? 0) < 0 ? "Expired" : `${formatCount(b.daysToExpiry)} days`}</StatusText> },
          ]}
        />
      )}
    </DashCard>
  );
}
