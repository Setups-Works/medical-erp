"use client";

import { EmptyState } from "@marunthagam/ui";
import { useActiveBranch } from "@/features/branches/useActiveBranch";
import { useLowStock } from "@/features/inventory/queries";
import { formatQty } from "@/features/inventory/utils";
import { DashCard } from "../DashCard";
import { MeterRow } from "../MeterRow";
import { CardState } from "./CardState";

export function LowStockCard({ className }: { className?: string }) {
  const { branch } = useActiveBranch();
  const low = useLowStock({ branchId: branch?.id }, 0);
  const rows = (low.data?.items ?? []).slice(0, 5);
  return (
    <DashCard title="Low stock" note={branch?.name ?? "below reorder level"} href="/inventory/low-stock/" linkLabel="View all" className={className}>
      {!low.data ? (
        <CardState query={low} />
      ) : rows.length === 0 ? (
        <EmptyState title="Nothing is below its reorder level." />
      ) : (
        <ul>
          {rows.map((r) => {
            // Sizes the bar only.
            const width = Math.min(100, Math.max(0, (Number(r.onHandQty) / Number(r.minQty)) * 100)) || 0;
            return <MeterRow key={`${r.itemId}-${r.branchId}`} label={r.itemName} note={`${r.branchName} · reorder at ${formatQty(r.minQty)}`} value={`${formatQty(r.onHandQty)} left`} width={width} tone={width < 30 ? "critical" : "warning"} />;
          })}
        </ul>
      )}
    </DashCard>
  );
}
