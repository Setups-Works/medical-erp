"use client";

import { EmptyState, formatMoney } from "@marunthagam/ui";
import { valueText } from "@/features/approvals/components/ApprovalsScreen";
import { useApprovals } from "@/features/approvals/queries";
import { DashCard } from "../DashCard";
import { MeterRow } from "../MeterRow";
import { CardState } from "./CardState";

/** A discount is a percent and a stock adjustment a count: only a rupee value is formatted as money. */
const isMoney = (a: { type?: string; amount?: string }) => valueText(a).startsWith("₹");

export function PendingApprovalsCard({ className }: { className?: string }) {
  const approvals = useApprovals("", "PENDING", "", 0, true);
  const rows = (approvals.data?.items ?? []).slice(0, 4);
  return (
    <DashCard title="Needs approval" note={approvals.data ? `${approvals.data.totalItems} pending` : undefined} href="/sales/approvals/" linkLabel="Review" className={className}>
      {!approvals.data ? (
        <CardState query={approvals} />
      ) : rows.length === 0 ? (
        <EmptyState title="Nothing is waiting." />
      ) : (
        <ul>
          {rows.map((a) => (
            <MeterRow key={a.id} label={a.summary} note={`${a.typeLabel} · ${a.requestedBy}`} value={a.amount == null ? "" : isMoney(a) ? formatMoney(a.amount) : valueText(a)} />
          ))}
        </ul>
      )}
    </DashCard>
  );
}
