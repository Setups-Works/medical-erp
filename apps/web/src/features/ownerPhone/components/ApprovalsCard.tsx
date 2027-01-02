"use client";

import { useState } from "react";
import type { ApprovalSummary } from "@marunthagam/api-client";
import { Button, EmptyState, formatDate } from "@marunthagam/ui";
import { approvalValue } from "@marunthagam/ui/approvals";
import { FormSheet } from "@/components/FormSheet";
import { ApprovalDetail } from "@/features/approvals/components/ApprovalsScreen";
import { CardState } from "@/features/dashboard/components/home/CardState";
import { DashCard } from "@/features/dashboard/components/DashCard";

/** Requests waiting for a decision (MOB-01). A tap opens the same request panel as /admin/approvals, so the same rules apply. */
export function ApprovalsCard({ query, className }: { query: { data?: { items?: ApprovalSummary[]; totalItems?: number }; isPending: boolean; isError: boolean; refetch: () => unknown }; className?: string }) {
  const [opened, setOpened] = useState<string | null>(null);
  const rows = query.data?.items ?? [];
  return (
    <DashCard title="Waiting for your approval" note={query.data ? `${query.data.totalItems} pending` : undefined} href="/admin/approvals/" linkLabel="All approvals" className={className} data-testid="owner-approvals">
      {!query.data ? (
        <CardState query={query} />
      ) : rows.length === 0 ? (
        <EmptyState title="Nothing is waiting." />
      ) : (
        <ul className="flex flex-col divide-y divide-line">
          {rows.map((a) => (
            <li key={a.id}>
              <Button variant="ghost" className="h-auto min-h-11 w-full pointer-coarse:h-auto justify-start gap-3 px-0 py-2.5 text-left font-normal whitespace-normal" onClick={() => setOpened(a.id ?? null)} data-testid="owner-approval">
                <span className="min-w-0 flex-1">
                  <span className="block text-[13.5px] break-words text-ink">{a.summary}</span>
                  <span className="block text-[12px] text-ink-4">{[a.typeLabel, a.requestedBy, formatDate((a.requestedAt ?? "").slice(0, 10))].filter(Boolean).join(" · ")}</span>
                </span>
                <span className="shrink-0 text-[13.5px] tabular-nums text-ink">{approvalValue(a)}</span>
              </Button>
            </li>
          ))}
        </ul>
      )}
      <FormSheet open={opened !== null} title="Approval request" onClose={() => setOpened(null)}>
        {opened && <ApprovalDetail id={opened} />}
      </FormSheet>
    </DashCard>
  );
}
