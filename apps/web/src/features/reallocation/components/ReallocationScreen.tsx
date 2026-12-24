"use client";

import Link from "next/link";
import { useState } from "react";
import { toast } from "sonner";
import type { ReallocationSuggestion } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataTable, EmptyState, FilterBar, ReportPage, Select, Skeleton, formatDate, type TableColumn } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCreateTransfer, useTransferOptions } from "@/features/transfers/queries";
import { useReallocation } from "../queries";
import { REASON, reasonText } from "../utils";

const ANY = "ANY";

/**
 * Stock reallocation (/inventory/reallocation, INV-22): stock that expires soon or has not sold for a while, with where it could
 * go: the branch that sells the medicine and is short of it, else the warehouse. "Create the transfer" sends it with the stock
 * transfer (earliest expiry first), so it leaves the branch at once and is in transit until the other branch receives it.
 * Needs inventory.reallocation.view; creating the transfer needs inventory.transfer.manage and work at the branch. Suggestions are
 * worked out from stock and sales each time; the thresholds are shown.
 */
export function ReallocationScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("inventory.reallocation.view");
  const canSend = permissions.has("inventory.transfer.manage");
  const denied = !permissions.isPending && !permissions.isError && !canView;
  const options = useTransferOptions();
  const [from, setFrom] = useState(ANY);
  const [reason, setReason] = useState(ANY);
  const list = useReallocation(from === ANY ? "" : from, reason === ANY ? "" : reason, canView);
  const create = useCreateTransfer();
  const [sent, setSent] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState<string | null>(null);

  if (denied) {
    return (
      <ReportPage eyebrow="Inventory" title="Stock reallocation">
        <Callout tone="warning">You don&rsquo;t have permission to see reallocation suggestions. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const d = list.data;
  const make = (s: ReallocationSuggestion) => {
    setBusy(s.id ?? "");
    create.mutate(
      { fromBranchId: s.fromBranchId ?? "", toBranchId: s.toBranchId ?? "", notes: `Reallocation: ${(REASON[s.reason ?? ""]?.label ?? "").toLowerCase()}`, lines: [{ itemId: s.itemId ?? "", qty: s.qty ?? "" }] },
      {
        onSuccess: (t) => {
          setSent((m) => ({ ...m, [s.id ?? ""]: t.docNo ?? "" }));
          toast.success(`Transfer ${t.docNo} sent to ${s.toBranchName}. It is in transit.`);
          void list.refetch();
        },
        onError: (e) => toast.error(problemMessage(e, "Couldn’t create the transfer.")),
        onSettled: () => setBusy(null),
      },
    );
  };
  const columns: TableColumn<ReallocationSuggestion>[] = [
    { key: "item", header: "Medicine", cell: (r) => <span className="flex flex-col"><span className="font-medium text-ink">{r.itemName}</span><span className="text-[12px] text-ink-3" data-testid="realloc-why">{reasonText(r, d?.nonMovingDays ?? 0)}</span></span> },
    { key: "reason", header: "Why", cell: (r) => <Badge tint={REASON[r.reason ?? ""]?.tint ?? "slate"}>{REASON[r.reason ?? ""]?.label ?? r.reason}</Badge> },
    { key: "from", header: "From", cell: (r) => <span>{r.fromBranchName}<span className="block text-[12px] text-ink-3">{`Holds ${r.onHandFrom}`}</span></span> },
    { key: "to", header: "To", cell: (r) => <span>{r.toBranchName}{r.toWarehouse && <span className="ml-1 text-[12px] text-ink-3">(warehouse)</span>}<span className="block text-[12px] text-ink-3">{`Holds ${r.onHandTo}`}</span></span> },
    { key: "exp", header: "Earliest expiry", cell: (r) => formatDate(r.earliestExpiry ?? "") },
    { key: "qty", header: "Move", numeric: true, cell: (r) => <span className="font-medium tabular-nums text-ink" data-testid="realloc-qty">{r.qty}</span> },
    {
      key: "act",
      header: "",
      cell: (r) =>
        sent[r.id ?? ""] ? (
          <Link href="/inventory/transfers/" className="text-[13px] underline" data-testid="realloc-sent">{`Sent: ${sent[r.id ?? ""]}`}</Link>
        ) : canSend ? (
          <Button size="sm" variant="outline" onClick={() => make(r)} loading={busy === r.id} disabled={busy !== null} data-testid="realloc-create">Create the transfer</Button>
        ) : null,
    },
  ];

  return (
    <ReportPage
      eyebrow="Inventory"
      title="Stock reallocation"
      description="Stock that expires soon or is not selling, and where it could go instead of expiring on the shelf."
      filters={
        <FilterBar onClear={() => { setFrom(ANY); setReason(ANY); }} canClear={from !== ANY || reason !== ANY} data-testid="realloc-filters">
          <Select value={from} onValueChange={setFrom} options={[{ value: ANY, label: "Any of my branches" }, ...(options.data?.fromBranches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))]} aria-label="From branch" />
          <Select value={reason} onValueChange={setReason} options={[{ value: ANY, label: "Any reason" }, ...Object.entries(REASON).map(([value, r]) => ({ value, label: r.label }))]} aria-label="Reason" />
        </FilterBar>
      }
    >
      {d && (
        <p className="text-[12.5px] text-ink-3" data-testid="realloc-thresholds">
          {`Short expiry: ${d.shortExpiryDays} days or fewer. Not selling: no sale for ${d.nonMovingDays} days. A branch is offered stock for ${d.coverDays} days of what it sold in the last ${d.demandWindowDays} days. Whole packs only.`}
        </p>
      )}
      {d?.cutShort && <Callout tone="info">Only the first suggestions are shown (soonest expiry first). Narrow it by branch or reason.</Callout>}
      {list.isError ? (
        <Callout tone="critical">{problemMessage(list.error, "Couldn’t work out the suggestions.")}</Callout>
      ) : list.isPending ? (
        <Skeleton className="h-40" />
      ) : (d?.items ?? []).length === 0 ? (
        <EmptyState title="Nothing to move. No stock is about to expire or sitting unsold." />
      ) : (
        <DataTable label="Reallocation suggestions" emptyTitle="Nothing to move." rows={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} data-testid="realloc-list" />
      )}
    </ReportPage>
  );
}
