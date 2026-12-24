"use client";

import { useState } from "react";
import type { StockLine } from "@marunthagam/api-client";
import { Button, Callout, DataList, Field, Pagination, ReportPage, SearchInput, Segmented, Select, formatCount, formatMoney } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { STOCK_PAGE_SIZE, useStock, useStockBranches, type StockView } from "../queries";
import { ANY, STOCK_PERMISSION, STOCK_VIEW_OPTIONS, formatQty, isSearchTooShort } from "../utils";
import { STOCK_COLUMNS, stockStacked } from "./StockOverviewScreen";
import { StockItemSheet } from "./StockItemSheet";

const VALUATION_NOTE = "Valued at each batch’s landed cost (rule to be confirmed).";

/**
 * Stock report (/reports/stock, RPT-04): the stock position per branch. Same rows as Stock overview, plus a branch picker,
 * so an owner can read one shop at a time or all together, with the value and quantity of the whole filter. A row opens
 * the medicine's batches and movement history. Read-only; needs inventory.stock.view (the API checks every call).
 */
export function StockReportScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [view, setView] = useState<StockView>("ALL");
  const [branchId, setBranchId] = useState<string>(ANY);
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<StockLine | null>(null);
  const branches = useStockBranches();
  const stock = useStock({ q, view: view === "ALL" ? undefined : view, branchId: branchId === ANY ? undefined : branchId }, page);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(STOCK_PERMISSION);

  const header = { eyebrow: "Reports", title: "Stock report", description: "The stock position by branch: what is on hand and what it is worth." };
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
  const filtered = Boolean(q) || view !== "ALL" || branchId !== ANY;
  const totals = stock.data?.totals;
  const figures = totals
    ? [
        { label: "Stock value", value: formatMoney(totals.totalValue), hint: "At landed cost" },
        { label: "Quantity on hand", value: formatQty(totals.totalQty) || "0" },
        { label: "Medicines", value: formatCount(totals.itemCount) },
      ]
    : undefined;

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end" data-testid="stock-report-filters">
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search medicine name or code" label="Search stock" data-testid="stock-report-search" />
        <Field label="Branch">
          <Select value={branchId} onValueChange={reset(setBranchId)} options={branchOptions} disabled={branches.isPending || branches.isError} />
        </Field>
        <Segmented aria-label="Show" value={view} onValueChange={(v) => reset(setView)(v as StockView)} options={STOCK_VIEW_OPTIONS} />
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
    </div>
  );

  const body = stock.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void stock.refetch()} data-testid="stock-report-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(stock.error, "Couldn't load the stock report.")}
    </Callout>
  ) : (
    <DataList
      items={stock.data?.items ?? []}
      getKey={(l) => l.itemId ?? ""}
      columns={STOCK_COLUMNS}
      stacked={stockStacked}
      onSelect={setSelected}
      selectedKey={selected?.itemId ?? null}
      loading={stock.isPending}
      emptyTitle={filtered ? "No medicines match." : "No stock yet. Stock appears here once purchases are received."}
      data-testid="stock-report-list"
    />
  );

  return (
    <>
      <ReportPage
        {...header}
        actions={<ExportButton permission={STOCK_PERMISSION} request={{ path: "/api/v1/stock", query: { q, view: view === "ALL" ? undefined : view, branchId: branchId === ANY ? undefined : branchId }, fallbackName: "stock.csv" }} data-testid="stock-report-export" />}
        filters={filters}
        figures={figures}
        footer={
          <div className="flex flex-col gap-3">
            <Pagination page={page} size={STOCK_PAGE_SIZE} totalItems={stock.data?.totalItems ?? 0} totalPages={stock.data?.totalPages ?? 0} onPageChange={setPage} busy={stock.isFetching} noun="medicines" />
            <p className="text-[12.5px] text-ink-3">{VALUATION_NOTE}</p>
          </div>
        }
      >
        {body}
      </ReportPage>
      <StockItemSheet item={selected} onClose={() => setSelected(null)} />
    </>
  );
}
