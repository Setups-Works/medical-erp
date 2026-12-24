"use client";

import { useSearchParams } from "next/navigation";
import { useState } from "react";
import type { BatchStockLine } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Field, Pagination, ReportPage, SearchInput, Segmented, Select, formatCount, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { BATCH_STOCK_PAGE_SIZE, useBatchStock, useStockBranches, type StockView } from "../queries";
import {
  ANY,
  BATCH_STATUS_FILTER_OPTIONS,
  STOCK_PERMISSION,
  STOCK_VIEW_OPTIONS,
  batchCost,
  batchStatusBadge,
  batchValueText,
  daysToExpiryText,
  expiryBadge,
  formatQty,
  isSearchTooShort,
  parseBatchStatus,
  parseStockView,
} from "../utils";
import { StockItemSheet } from "./StockItemSheet";

const VALUATION_NOTE = "Valued at each batch’s landed cost, else its purchase rate (rule to be confirmed).";

type SelectedItem = { itemId?: string; itemName?: string; itemCode?: string };

/**
 * Batch stock (/inventory/batches, INV-01): every batch of every medicine with its batch no, mfg date, expiry, MRP,
 * cost, quantity and value, per branch, earliest expiry first, with totals for the whole filter. Filters: search
 * (medicine, code or batch no), All / In stock / Near expiry / Expired, branch and status. A row opens the medicine's
 * drawer (all its batches and its movement history). Read-only; needs inventory.stock.view (the API checks every call).
 * Keyboard: "/" focuses search, Esc clears it, filters and rows are reachable by Tab, Esc closes the drawer.
 */
export function BatchStockScreen() {
  const permissions = usePermissions();
  const initialView = parseStockView(useSearchParams().get("view"));
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [view, setView] = useState<StockView>(initialView);
  const [branchId, setBranchId] = useState<string>(ANY);
  const [status, setStatus] = useState<string>(ANY);
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<SelectedItem | null>(null);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(STOCK_PERMISSION);
  const branches = useStockBranches();
  const batches = useBatchStock(
    { q, view: view === "ALL" ? undefined : view, branchId: branchId === ANY ? undefined : branchId, status: parseBatchStatus(status) },
    page,
  );

  const header = { eyebrow: "Inventory", title: "Batch stock", description: "Every batch on hand, branch by branch: expiry, MRP, cost and quantity." };

  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see stock. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  // Every filter change starts again from the first page.
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const branchOptions = [{ value: ANY, label: "All branches" }, ...(branches.data ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];
  const filtered = Boolean(q) || view !== "ALL" || branchId !== ANY || status !== ANY;
  const totals = batches.data?.totals;
  const figures = totals
    ? [
        { label: "Stock value", value: formatMoney(totals.totalValue), hint: "At landed cost" },
        { label: "Quantity on hand", value: formatQty(totals.totalQty) || "0" },
        { label: "Batches", value: formatCount(totals.batchCount) },
      ]
    : undefined;

  const filters = (
    <div className="flex flex-col gap-3" data-testid="batch-filters">
      <div className="flex flex-col gap-2 lg:flex-row lg:items-center">
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search medicine, code or batch no" label="Search batches" data-testid="batch-search" />
        <Segmented aria-label="Show" value={view} onValueChange={(v) => reset(setView)(v as StockView)} options={STOCK_VIEW_OPTIONS} />
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
      <div className="grid gap-3 sm:grid-cols-2 lg:max-w-[560px]">
        <Field label="Branch">
          <Select value={branchId} onValueChange={reset(setBranchId)} options={branchOptions} disabled={branches.isPending || branches.isError} />
        </Field>
        <Field label="Status">
          <Select value={status} onValueChange={reset(setStatus)} options={BATCH_STATUS_FILTER_OPTIONS} />
        </Field>
      </div>
    </div>
  );

  const body = batches.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void batches.refetch()} data-testid="batch-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(batches.error, "Couldn't load the batches.")}
    </Callout>
  ) : (
    <DataList
      items={batches.data?.items ?? []}
      getKey={(b) => b.id ?? ""}
      columns={BATCH_COLUMNS}
      stacked={batchStacked}
      onSelect={(b) => setSelected({ itemId: b.itemId, itemName: b.itemName, itemCode: b.itemCode })}
      loading={batches.isPending}
      emptyTitle={filtered ? "No batches match." : "No batches yet. Batches appear here once purchases are received."}
      data-testid="batch-list"
    />
  );

  return (
    <>
      <ReportPage
        {...header}
        actions={<ExportButton permission={STOCK_PERMISSION} request={{ path: "/api/v1/stock/batches", query: { q, view: view === "ALL" ? undefined : view, branchId: branchId === ANY ? undefined : branchId, status: parseBatchStatus(status) }, fallbackName: "stock-batches.csv" }} data-testid="batch-stock-export" />}
        filters={filters}
        figures={figures}
        footer={
          <div className="flex flex-col gap-3">
            <Pagination page={page} size={BATCH_STOCK_PAGE_SIZE} totalItems={batches.data?.totalItems ?? 0} totalPages={batches.data?.totalPages ?? 0} onPageChange={setPage} busy={batches.isFetching} noun="batches" />
            <p className="text-[12.5px] text-ink-3" data-testid="batch-valuation-note">
              {VALUATION_NOTE}
            </p>
          </div>
        }
      >
        <div data-testid="batch-stock">{body}</div>
      </ReportPage>
      <StockItemSheet item={selected} onClose={() => setSelected(null)} />
    </>
  );
}

function BatchCell({ batch }: { batch: BatchStockLine }) {
  const badge = batchStatusBadge(batch.status);
  return (
    <>
      <span className="block truncate font-mono text-[13px] text-ink" title={batch.batchNo}>
        {batch.batchNo}
      </span>
      <span className="flex flex-wrap items-center gap-x-2 gap-y-1 text-[12px] text-ink-3">
        <span>{batch.mfgDate ? `Mfg ${formatDate(batch.mfgDate)}` : "No mfg date"}</span>
        {badge && <Badge tint={badge.tint}>{badge.label}</Badge>}
      </span>
    </>
  );
}

function ExpiryCell({ batch }: { batch: BatchStockLine }) {
  const badge = expiryBadge(batch.expiryState);
  return (
    <>
      <span className="flex flex-wrap items-center gap-2">
        <span className="tabular-nums text-ink-2">{batch.expiryDate ? formatDate(batch.expiryDate) : ""}</span>
        {badge && <Badge tint={badge.tint}>{badge.label}</Badge>}
      </span>
      <span className="block text-[12px] text-ink-3">{daysToExpiryText(batch.daysToExpiry)}</span>
    </>
  );
}

function CostCell({ batch }: { batch: BatchStockLine }) {
  const cost = batchCost(batch);
  if (!cost) return <span className="text-ink-3">Not recorded</span>;
  return (
    <>
      <span className="block">{cost.amount}</span>
      <span className="block text-[12px] text-ink-3">{cost.basis}</span>
    </>
  );
}

export const BATCH_COLUMNS: DataColumn<BatchStockLine>[] = [
  { id: "batch", header: "Batch", track: "minmax(0,1.1fr)", cell: (b) => <BatchCell batch={b} /> },
  {
    id: "item",
    header: "Medicine",
    track: "minmax(0,1.8fr)",
    cell: (b) => (
      <>
        <span className="block truncate text-[13.5px] font-medium text-ink">{b.itemName}</span>
        <span className="block truncate text-[12px] text-ink-3">
          {b.itemCode ? <span className="font-mono">{b.itemCode}</span> : null}
          {b.itemCode ? " · " : null}
          {b.branchName}
        </span>
      </>
    ),
  },
  { id: "expiry", header: "Expiry", track: "minmax(0,1.3fr)", cell: (b) => <ExpiryCell batch={b} /> },
  { id: "mrp", header: "MRP", track: "96px", className: "text-right tabular-nums", cell: (b) => formatMoney(b.mrp) },
  { id: "cost", header: "Cost", track: "112px", className: "text-right tabular-nums", cell: (b) => <CostCell batch={b} /> },
  { id: "qty", header: "On hand", track: "88px", className: "text-right tabular-nums", cell: (b) => formatQty(b.qty) },
  { id: "value", header: "Value", track: "120px", className: "text-right tabular-nums", cell: (b) => <span className={b.value ? undefined : "text-ink-3"}>{batchValueText(b.value)}</span> },
];

export function batchStacked(b: BatchStockLine) {
  const cost = batchCost(b);
  const status = batchStatusBadge(b.status);
  const expiry = expiryBadge(b.expiryState);
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{b.itemName}</span>
        <span className="shrink-0 text-[13px] tabular-nums text-ink">{formatQty(b.qty)} on hand</span>
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
        <span className="font-mono text-ink-2">{b.batchNo}</span>
        <span>{b.branchName}</span>
        <span className="tabular-nums">MRP {formatMoney(b.mrp)}</span>
        <span className="tabular-nums">{cost ? `${cost.basis} ${cost.amount}` : "Cost not recorded"}</span>
      </span>
      <span className="flex flex-wrap items-center gap-2 text-[12px] text-ink-3">
        <span className="tabular-nums">Exp {b.expiryDate ? formatDate(b.expiryDate) : ""}</span>
        {expiry && <Badge tint={expiry.tint}>{expiry.label}</Badge>}
        {status && <Badge tint={status.tint}>{status.label}</Badge>}
        <span className="tabular-nums">{batchValueText(b.value)}</span>
      </span>
    </>
  );
}
