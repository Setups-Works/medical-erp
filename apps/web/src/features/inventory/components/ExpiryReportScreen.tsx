"use client";

import { useState } from "react";
import { Button, Callout, DataList, Field, Pagination, ReportPage, SearchInput, Segmented, Select, formatCount, formatMoney } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { BATCH_STOCK_PAGE_SIZE, useBatchStock, useStockBranches } from "../queries";
import { ANY, STOCK_PERMISSION, formatQty, isSearchTooShort } from "../utils";
import { BATCH_COLUMNS, batchStacked } from "./BatchStockScreen";

type ExpiryView = "NEAR_EXPIRY" | "EXPIRED";
const VIEW_OPTIONS = [
  { value: "NEAR_EXPIRY", label: "Near expiry" },
  { value: "EXPIRED", label: "Expired" },
] as const;
const VALUATION_NOTE = "Valued at each batch’s landed cost, else its purchase rate (rule to be confirmed). The near-expiry window is set by the business, not on this screen.";

/**
 * Expiry report (/reports/expiry, RPT-05): batches that are about to expire or already have, with stock still on hand,
 * earliest expiry first, per branch, with the value at risk of the whole filter. Reads the batch stock list
 * (inventory /api/v1/stock/batches) with its Near expiry / Expired view. Read-only; needs inventory.stock.view.
 * Not built: near-expiry grouped by supplier for returns (batches do not record which supplier they came from yet).
 */
export function ExpiryReportScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [view, setView] = useState<ExpiryView>("NEAR_EXPIRY");
  const [branchId, setBranchId] = useState<string>(ANY);
  const [page, setPage] = useState(0);
  const branches = useStockBranches();
  const batches = useBatchStock({ q, view, branchId: branchId === ANY ? undefined : branchId }, page);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(STOCK_PERMISSION);

  const header = { eyebrow: "Reports", title: "Expiry report", description: "Stock that is close to its expiry date or already past it, and what it is worth." };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see stock. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const branchOptions = [{ value: ANY, label: "All branches" }, ...(branches.data ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];
  const totals = batches.data?.totals;
  const figures = totals
    ? [
        { label: view === "EXPIRED" ? "Value expired" : "Value near expiry", value: formatMoney(totals.totalValue), hint: "At landed cost" },
        { label: "Quantity", value: formatQty(totals.totalQty) || "0" },
        { label: "Batches", value: formatCount(totals.batchCount) },
      ]
    : undefined;

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end" data-testid="expiry-filters">
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search medicine, code or batch no" label="Search batches" data-testid="expiry-search" />
        <Field label="Branch">
          <Select value={branchId} onValueChange={reset(setBranchId)} options={branchOptions} disabled={branches.isPending || branches.isError} />
        </Field>
        <Segmented aria-label="Show" value={view} onValueChange={(v) => reset(setView)(v as ExpiryView)} options={VIEW_OPTIONS} />
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
    </div>
  );

  const body = batches.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void batches.refetch()} data-testid="expiry-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(batches.error, "Couldn't load the expiry report.")}
    </Callout>
  ) : (
    <DataList
      items={batches.data?.items ?? []}
      getKey={(b) => b.id ?? ""}
      columns={BATCH_COLUMNS}
      stacked={batchStacked}
      loading={batches.isPending}
      emptyTitle={q || branchId !== ANY ? "No batches match." : view === "EXPIRED" ? "No expired stock." : "Nothing is close to expiry."}
      data-testid="expiry-list"
    />
  );

  return (
    <ReportPage
      {...header}
      actions={<ExportButton permission={STOCK_PERMISSION} request={{ path: "/api/v1/stock/batches", query: { q, view, branchId: branchId === ANY ? undefined : branchId }, fallbackName: "stock-batches.csv" }} data-testid="expiry-report-export" />}
      filters={filters}
      figures={figures}
      footer={
        <div className="flex flex-col gap-3">
          <Pagination page={page} size={BATCH_STOCK_PAGE_SIZE} totalItems={batches.data?.totalItems ?? 0} totalPages={batches.data?.totalPages ?? 0} onPageChange={setPage} busy={batches.isFetching} noun="batches" />
          <p className="text-[12.5px] text-ink-3">{VALUATION_NOTE}</p>
        </div>
      }
    >
      {body}
    </ReportPage>
  );
}
