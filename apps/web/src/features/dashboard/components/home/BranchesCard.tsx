"use client";

import { EmptyState, formatMoney } from "@marunthagam/ui";
import { useBranchDashboard } from "../../queries";
import { rankBranches } from "../../branches";
import { barHeights } from "../../trend";
import { DashCard } from "../DashCard";
import { MeterRow } from "../MeterRow";
import { CardState } from "./CardState";

export function BranchesCard({ className }: { className?: string }) {
  const dashboard = useBranchDashboard("", "");
  const rows = rankBranches(dashboard.data?.branches ?? [], "sales").slice(0, 5);
  const widths = barHeights(rows.map((r) => r.sales ?? "0"));
  return (
    <DashCard title="Branches" note="this month" href="/dashboard/branches/" linkLabel="Compare" className={className}>
      {!dashboard.data ? (
        <CardState query={dashboard} />
      ) : rows.length === 0 ? (
        <EmptyState title="No branches yet." />
      ) : (
        <ul>
          {rows.map((r, i) => (
            <MeterRow key={r.branchId} label={r.name} value={formatMoney(r.sales)} width={widths[i]} tone={i === 0 ? "accent" : "data"} />
          ))}
        </ul>
      )}
    </DashCard>
  );
}
