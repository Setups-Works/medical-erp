"use client";

import Link from "next/link";
import { useState } from "react";
import type { AdjustmentSummary } from "@marunthagam/api-client";
import { Button, Callout, DataList, ListPage, Pagination, SearchInput, Segmented, formatCount, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { formatDateTime } from "@/features/reports/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ADJUSTMENT_PAGE_SIZE, useAdjustments, type AdjustmentStatusFilter } from "../queries";
import { ADJUSTMENT_CREATE, ADJUSTMENT_STATUS_OPTIONS, ADJUSTMENT_VIEW, NEW_ADJUSTMENT_HREF, RULE_SOMEONE_ELSE, isSearchTooShort } from "../utils";
import { AdjustmentSheet } from "./AdjustmentSheet";
import { AdjustmentStatusBadge } from "./AdjustmentStatusBadge";

type StatusChoice = "ALL" | AdjustmentStatusFilter;

/**
 * Stock adjustments (/inventory/adjustments, INV-07): manual changes to the stock of a batch (damage, theft, a count
 * correction) with a reason. One person writes it, someone else approves it, and only then does stock move. A row opens
 * its drawer (lines, who decided, Approve / Reject / Cancel). Needs inventory.adjustment.view; "New adjustment" needs
 * .create. "/" focuses search, Esc clears it, rows are buttons.
 */
export function AdjustmentsScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState<StatusChoice>("ALL");
  const [page, setPage] = useState(0);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const adjustments = useAdjustments({ q, status: status === "ALL" ? undefined : status }, page);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(ADJUSTMENT_VIEW);
  const canCreate = permissions.has(ADJUSTMENT_CREATE);

  const header = {
    eyebrow: "Inventory",
    title: "Stock adjustments",
    description: "Damage, theft, samples and count corrections, each with a reason and a second person’s approval.",
    actions: !denied && canCreate ? (
      <Link href={NEW_ADJUSTMENT_HREF} data-testid="new-adjustment" className="inline-flex h-8 items-center rounded-ctl bg-accent px-3 text-[13px] font-medium text-paper hover:opacity-90 pointer-coarse:h-10">
        New adjustment
      </Link>
    ) : undefined,
  };
  if (denied) {
    return (
      <ListPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see stock adjustments. Ask the business owner if you need it.</Callout>
      </ListPage>
    );
  }

  const list = adjustments.data?.items ?? [];
  const filtered = Boolean(q) || status !== "ALL";
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };

  const body = adjustments.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void adjustments.refetch()}>
          Try again
        </Button>
      }
    >
      {problemMessage(adjustments.error, "Couldn't load the stock adjustments.")}
    </Callout>
  ) : (
    <DataList
      items={list}
      getKey={(a) => a.id ?? ""}
      columns={COLUMNS}
      stacked={stacked}
      onSelect={(a) => setSelectedId(a.id ?? null)}
      selectedKey={selectedId}
      loading={adjustments.isPending}
      emptyTitle={filtered ? "No adjustments match." : "No stock adjustments yet."}
      data-testid="adjustment-list"
    />
  );

  return (
    <>
      <ListPage
        {...header}
        toolbar={
          <>
            <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search number or note" label="Search adjustments" data-testid="adjustment-search" />
            <Segmented aria-label="Status" value={status} onValueChange={(v) => reset(setStatus)(v as StatusChoice)} options={ADJUSTMENT_STATUS_OPTIONS} />
          </>
        }
        hint={isSearchTooShort(search) ? "Type at least 2 letters to search." : RULE_SOMEONE_ELSE}
        footer={<Pagination page={page} size={ADJUSTMENT_PAGE_SIZE} totalItems={adjustments.data?.totalItems ?? 0} totalPages={adjustments.data?.totalPages ?? 0} onPageChange={setPage} busy={adjustments.isFetching} noun="adjustments" />}
      >
        {body}
      </ListPage>
      <AdjustmentSheet id={selectedId} onClose={() => setSelectedId(null)} />
    </>
  );
}

const COLUMNS: DataColumn<AdjustmentSummary>[] = [
  { id: "doc", header: "Number", track: "minmax(0,1.3fr)", className: "font-mono text-[13px] font-medium text-ink", cell: (a) => a.docNo },
  { id: "reason", header: "Reason", track: "minmax(0,1.6fr)", cell: (a) => <ReasonCell a={a} /> },
  { id: "branch", header: "Branch", track: "minmax(0,1fr)", className: "truncate text-ink-2", cell: (a) => a.branchName },
  { id: "lines", header: "Lines", track: "60px", className: "text-right tabular-nums", cell: (a) => formatCount(a.lineCount ?? 0) },
  { id: "by", header: "Written by", track: "minmax(0,1.4fr)", cell: (a) => <WhoCell a={a} /> },
  { id: "status", header: "Status", track: "170px", cell: (a) => <AdjustmentStatusBadge status={a.status} /> },
];

function ReasonCell({ a }: { a: AdjustmentSummary }) {
  return (
    <>
      <span className="block truncate text-[13.5px] text-ink">{a.reasonLabel}</span>
      {a.note && <span className="block truncate text-[12px] text-ink-3">{a.note}</span>}
    </>
  );
}

function WhoCell({ a }: { a: AdjustmentSummary }) {
  return (
    <>
      <span className="block truncate text-[13px] text-ink-2">{a.createdByName}</span>
      <span className="block text-[12px] text-ink-3">{formatDateTime(a.createdAt)}</span>
    </>
  );
}

function stacked(a: AdjustmentSummary) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="font-mono text-[13px] font-medium text-ink">{a.docNo}</span>
        <span className="min-w-0 flex-1 truncate text-[13.5px] text-ink">{a.reasonLabel}</span>
        <AdjustmentStatusBadge status={a.status} />
      </span>
      <span className="text-[12px] text-ink-3">
        {a.branchName} · {formatCount(a.lineCount ?? 0)} {a.lineCount === 1 ? "line" : "lines"} · {a.createdByName} · {formatDateTime(a.createdAt)}
      </span>
    </>
  );
}
