"use client";

import { EmptyState } from "@marunthagam/ui";
import { approvalValue } from "@marunthagam/ui/approvals";
import { useApprovals } from "@/features/approvals/queries";
import { DashCard } from "../DashCard";
import { MeterRow } from "../MeterRow";
import { CardState } from "./CardState";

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
            <MeterRow key={a.id} label={a.summary} note={`${a.typeLabel} · ${a.requestedBy}`} value={approvalValue(a)} />
          ))}
        </ul>
      )}
    </DashCard>
  );
}
