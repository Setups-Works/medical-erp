"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import type { RecallLine } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Field, Pagination, ReportPage, SearchInput, Segmented, Select, formatCount, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { RECALL_PAGE_SIZE, useRecalls, useStockBranches, type RecallFilter } from "../queries";
import { ANY, STOCK_PERMISSION, batchHref, batchStatusBadge, expiryBadge, formatQty, isSearchTooShort } from "../utils";

const STATUS_OPTIONS = [
  { value: ANY, label: "All" },
  { value: "RECALLED", label: "Recalled" },
  { value: "BLOCKED", label: "Blocked" },
];

/**
 * Batch recalls (/inventory/recalls, INV-20): every blocked and recalled batch, branch by branch, with the reason and
 * what is still on hand, recalled first. Filters: search (medicine, code or batch no), status and branch. A row opens
 * the batch, where it is blocked, recalled or released. The note links to who bought a batch (RPT-14).
 * Needs inventory.stock.view (the API checks every call). Keyboard: "/" focuses search, Esc clears it.
 */
export function BatchRecallsScreen() {
  const router = useRouter();
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState<string>(ANY);
  const [branchId, setBranchId] = useState<string>(ANY);
  const [page, setPage] = useState(0);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(STOCK_PERMISSION);
  const branches = useStockBranches();
  const recalls = useRecalls(
    { q, status: status === ANY ? undefined : (status as RecallFilter["status"]), branchId: branchId === ANY ? undefined : branchId },
    page,
  );

  const header = { eyebrow: "Inventory", title: "Batch recalls", description: "Batches that are blocked or recalled, and what is still on your shelves." };

  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see stock. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  // Every filter change starts again from the first page.
  const reset = (set: (v: string) => void) => (v: string) => {
    set(v);
    setPage(0);
  };
  const branchOptions = [{ value: ANY, label: "All branches" }, ...(branches.data ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];
  const filtered = Boolean(q) || status !== ANY || branchId !== ANY;
  const figures = recalls.data
    ? [
        { label: "Batch entries", value: formatCount(recalls.data.totalItems), hint: "One per batch and branch" },
        { label: "Quantity still on hand", value: formatQty(recalls.data.totalQty) || "0" },
      ]
    : undefined;

  const filters = (
    <div className="flex flex-col gap-3" data-testid="recall-filters">
      <div className="flex flex-col gap-2 lg:flex-row lg:items-center">
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search medicine, code or batch no" label="Search recalls" data-testid="recall-search" />
        <Segmented aria-label="Status" value={status} onValueChange={reset(setStatus)} options={STATUS_OPTIONS} />
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
      <div className="sm:max-w-[270px]">
        <Field label="Branch">
          <Select value={branchId} onValueChange={reset(setBranchId)} options={branchOptions} disabled={branches.isPending || branches.isError} />
        </Field>
      </div>
    </div>
  );

  return (
    <ReportPage
      {...header}
      filters={filters}
      figures={figures}
      footer={
        <div className="flex flex-col gap-3">
          <Pagination page={page} size={RECALL_PAGE_SIZE} totalItems={recalls.data?.totalItems ?? 0} totalPages={recalls.data?.totalPages ?? 0} onPageChange={setPage} busy={recalls.isFetching} noun="batches" />
          <p className="text-[12.5px] text-ink-3" data-testid="recall-not-built">
            To block, recall or release a batch, open it. See who bought it under <Link href="/reports/sales/batches/" className="underline underline-offset-2 hover:text-ink">Batch-wise sales</Link>, or send it back with a <Link href="/purchase/returns/new/" className="underline underline-offset-2 hover:text-ink">purchase return</Link>.
          </p>
        </div>
      }
    >
      <div data-testid="batch-recalls">
        {recalls.isError ? (
          <Callout
            tone="critical"
            action={
              <Button variant="outline" size="sm" onClick={() => void recalls.refetch()} data-testid="recall-retry">
                Try again
              </Button>
            }
          >
            {problemMessage(recalls.error, "Couldn't load the recalls.")}
          </Callout>
        ) : (
          <DataList
            items={recalls.data?.items ?? []}
            getKey={(r) => r.id ?? ""}
            columns={COLUMNS}
            stacked={stacked}
            onSelect={(r) => router.push(batchHref(r.id ?? ""))}
            loading={recalls.isPending}
            emptyTitle={filtered ? "No batches match." : "No batch is blocked or recalled."}
            data-testid="recall-list"
          />
        )}
      </div>
    </ReportPage>
  );
}

function StatusBadge({ status }: { status?: string }) {
  const badge = batchStatusBadge(status);
  return badge ? <Badge tint={badge.tint}>{badge.label}</Badge> : null;
}

function Expiry({ line }: { line: RecallLine }) {
  const badge = expiryBadge(line.expiryState);
  return (
    <span className="flex flex-wrap items-center gap-2">
      <span className="tabular-nums">{line.expiryDate ? formatDate(line.expiryDate) : ""}</span>
      {badge && <Badge tint={badge.tint}>{badge.label}</Badge>}
    </span>
  );
}

const COLUMNS: DataColumn<RecallLine>[] = [
  {
    id: "batch",
    header: "Batch",
    track: "minmax(0,1fr)",
    cell: (r) => (
      <>
        <span className="block truncate font-mono text-[13px] text-ink" title={r.batchNo}>
          {r.batchNo}
        </span>
        <StatusBadge status={r.status} />
      </>
    ),
  },
  {
    id: "item",
    header: "Medicine",
    track: "minmax(0,1.6fr)",
    cell: (r) => (
      <>
        <span className="block truncate text-[13.5px] font-medium text-ink">{r.itemName}</span>
        <span className="block truncate text-[12px] text-ink-3">
          {r.itemCode ? `${r.itemCode} · ` : ""}
          {r.branchName}
        </span>
      </>
    ),
  },
  {
    id: "reason",
    header: "Reason",
    track: "minmax(0,1.8fr)",
    cell: (r) => <span className="line-clamp-2 text-[13px] text-ink-2">{r.reason || "No reason recorded"}</span>,
  },
  { id: "expiry", header: "Expiry", track: "minmax(0,1.1fr)", cell: (r) => <Expiry line={r} /> },
  { id: "mrp", header: "MRP", track: "88px", className: "text-right tabular-nums", cell: (r) => formatMoney(r.mrp) },
  { id: "qty", header: "On hand", track: "80px", className: "text-right tabular-nums", cell: (r) => formatQty(r.qty) || "0" },
];

function stacked(r: RecallLine) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{r.itemName}</span>
        <span className="shrink-0 text-[13px] tabular-nums text-ink">{formatQty(r.qty) || "0"} on hand</span>
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
        <StatusBadge status={r.status} />
        <span className="font-mono text-ink-2">{r.batchNo}</span>
        <span>{r.branchName}</span>
        <Expiry line={r} />
      </span>
      <span className="text-[12px] text-ink-2">{r.reason || "No reason recorded"}</span>
    </>
  );
}
