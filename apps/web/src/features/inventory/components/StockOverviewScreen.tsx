"use client";

import { useSearchParams } from "next/navigation";
import { useState } from "react";
import type { StockLine } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Pagination, ReportPage, SearchInput, Segmented, formatCount, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { STOCK_PAGE_SIZE, useStock, type StockView } from "../queries";
import { STOCK_PERMISSION, STOCK_VIEW_OPTIONS, batchValueText, formatQty, isSearchTooShort, parseStockView, rowExpiryBadge } from "../utils";
import { StockItemSheet } from "./StockItemSheet";

const VALUATION_NOTE = "Valued at each batch’s landed cost (rule to be confirmed).";

/**
 * Stock overview (/inventory/stock, RPT-04 current stock + INV-10 valuation): every medicine with stock on hand, how many
 * batches, its value and the earliest expiry, with totals for the whole filter. A row opens a drawer with the batches and
 * the movement history. Read-only; needs inventory.stock.view (the API checks every call). The branch is the one the
 * shell sends as X-Branch-Id; there is no branch picker here until a branch options source exists for this permission.
 * Keyboard: "/" focuses search, Esc clears it, rows are buttons, Esc closes the drawer.
 */
export function StockOverviewScreen() {
  const permissions = usePermissions();
  const params = useSearchParams();
  const initialView = parseStockView(params.get("view"));
  // ?q= comes from the Expiry dashboard's medicine links.
  const [search, setSearch] = useState(() => params.get("q") ?? "");
  const q = searchTerm(useDebouncedValue(search));
  const [view, setView] = useState<StockView>(initialView);
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<StockLine | null>(null);
  const stock = useStock({ q, view: view === "ALL" ? undefined : view }, page);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(STOCK_PERMISSION);

  const header = { eyebrow: "Inventory", title: "Stock overview", description: "What is on the shelves now, batch by batch, and what it is worth." };

  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see stock. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const changeView = (next: StockView) => {
    setView(next);
    setPage(0);
  };
  const changeSearch = (next: string) => {
    setSearch(next);
    setPage(0);
  };
  const filtered = Boolean(q) || view !== "ALL";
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
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center" data-testid="stock-filters">
        <SearchInput value={search} onChange={changeSearch} placeholder="Search medicine name or code" label="Search stock" data-testid="stock-search" />
        <Segmented aria-label="Show" value={view} onValueChange={(v) => changeView(v as StockView)} options={STOCK_VIEW_OPTIONS} />
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
    </div>
  );

  const list = stock.data?.items ?? [];
  const body = stock.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void stock.refetch()} data-testid="stock-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(stock.error, "Couldn't load the stock.")}
    </Callout>
  ) : (
    <DataList
      items={list}
      getKey={(l) => l.itemId ?? ""}
      columns={STOCK_COLUMNS}
      stacked={stockStacked}
      onSelect={setSelected}
      selectedKey={selected?.itemId ?? null}
      loading={stock.isPending}
      emptyTitle={filtered ? "No medicines match." : "No stock yet. Stock appears here once purchases are received."}
      data-testid="stock-list"
    />
  );

  return (
    <>
      <ReportPage
        {...header}
        actions={<ExportButton permission={STOCK_PERMISSION} request={{ path: "/api/v1/stock", query: { q, view: view === "ALL" ? undefined : view }, fallbackName: "stock.csv" }} data-testid="stock-export" />}
        filters={filters}
        figures={figures}
        footer={
          <div className="flex flex-col gap-3">
            <Pagination page={page} size={STOCK_PAGE_SIZE} totalItems={stock.data?.totalItems ?? 0} totalPages={stock.data?.totalPages ?? 0} onPageChange={setPage} busy={stock.isFetching} noun="medicines" />
            <p className="text-[12.5px] text-ink-3" data-testid="stock-valuation-note">
              {VALUATION_NOTE}
            </p>
          </div>
        }
      >
        <div data-testid="stock-overview">{body}</div>
      </ReportPage>
      <StockItemSheet item={selected} onClose={() => setSelected(null)} />
    </>
  );
}

function ExpiryCell({ line }: { line: StockLine }) {
  const badge = rowExpiryBadge(line);
  return (
    <span className="flex flex-wrap items-center gap-2">
      <span className="tabular-nums text-ink-2">{line.earliestExpiry ? formatDate(line.earliestExpiry) : "No expiry"}</span>
      {badge && <Badge tint={badge.tint}>{badge.label}</Badge>}
    </span>
  );
}

export const STOCK_COLUMNS: DataColumn<StockLine>[] = [
  {
    id: "item",
    header: "Medicine",
    track: "minmax(0,2fr)",
    cell: (l) => (
      <>
        <span className="block truncate text-[13.5px] font-medium text-ink">{l.itemName}</span>
        <span className="block font-mono text-[12px] text-ink-3">{[l.itemCode, l.racks && `Rack ${l.racks}`].filter(Boolean).join(" · ")}</span>
      </>
    ),
  },
  { id: "qty", header: "On hand", track: "100px", className: "text-right tabular-nums", cell: (l) => formatQty(l.onHandQty) },
  { id: "batches", header: "Batches", track: "80px", className: "text-right tabular-nums", cell: (l) => formatCount(l.batchCount) },
  { id: "value", header: "Value", track: "140px", className: "text-right tabular-nums", cell: (l) => <span className={l.stockValue ? undefined : "text-ink-3"}>{batchValueText(l.stockValue)}</span> },
  { id: "expiry", header: "Earliest expiry", track: "minmax(0,1.4fr)", cell: (l) => <ExpiryCell line={l} /> },
];

export function stockStacked(l: StockLine) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{l.itemName}</span>
        <span className="shrink-0 text-[13px] tabular-nums text-ink">{formatQty(l.onHandQty)} on hand</span>
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
        <span className="font-mono">{[l.itemCode, l.racks && `Rack ${l.racks}`].filter(Boolean).join(" · ")}</span>
        <span>
          {formatCount(l.batchCount)} {l.batchCount === 1 ? "batch" : "batches"}
        </span>
        <span className="tabular-nums">{batchValueText(l.stockValue)}</span>
      </span>
      <ExpiryCell line={l} />
    </>
  );
}
