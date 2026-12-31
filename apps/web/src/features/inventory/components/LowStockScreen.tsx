"use client";

import { useState } from "react";
import type { LowStockLine } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Pagination, ReportPage, SearchInput, Segmented, Select, Tabs, TabsContent, TabsList, TabsTrigger, formatCount, type DataColumn } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { LOW_STOCK_PAGE_SIZE, useLowStock, useRackBranches, useReorderLevels, type LowStockView } from "../queries";
import { LOWSTOCK_VIEW, LOW_STOCK_NOT_BUILT, LOW_VIEW_OPTIONS, REORDER_MANAGE, SUGGESTION_NOTE, branchChoices, formatQty, isSearchTooShort, lowStateBadge, suggestedText } from "../utils";
import { ReorderLevelForm } from "./ReorderLevelForm";
import { ReorderLevelsPanel } from "./ReorderLevelsPanel";

const ALL_BRANCHES = "ALL";

/**
 * Low stock (/inventory/low-stock, INV-06): the medicines at or below the reorder level set for their branch, with the
 * quantity the API suggests ordering. Figures (Low, Out of stock, Levels set) count every level that matches the search
 * and branch, whatever the view. A second tab lists the levels that are set; with inventory.reorder.manage a "Set reorder
 * level" drawer creates one and each level can be changed or removed. Ordering from the suggestions is not built and the
 * page says so. "/" focuses search, Esc clears it, the view and tabs work with arrow keys.
 */
export function LowStockScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [view, setView] = useState<LowStockView>("LOW");
  const [branchId, setBranchId] = useState(ALL_BRANCHES);
  const [tab, setTab] = useState("low");
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  const branchFilter = branchId === ALL_BRANCHES ? undefined : branchId;
  const low = useLowStock({ q, view, branchId: branchFilter }, page);
  // Branch names for the filter and the drawer come from the levels already set, so the list is only asked for on its tab.
  const levelsForBranches = useReorderLevels({}, 0, tab === "levels");
  const team = useRackBranches();
  const canManage = permissions.has(REORDER_MANAGE);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(LOWSTOCK_VIEW);

  const header = {
    eyebrow: "Inventory",
    title: "Low stock",
    description: "Medicines at or below their reorder level, and how much to order.",
    actions: !denied && canManage ? <Button onClick={() => setAdding(true)} data-testid="set-level">Set reorder level</Button> : undefined,
  };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see low stock. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const list = low.data?.items ?? [];
  const branches = branchChoices(team.data?.branches, [...list, ...(levelsForBranches.data?.items ?? [])]);
  const branchesNote = team.isError ? "The full branch list isn’t available to you, so only branches that already have levels are offered." : undefined;
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const summary = low.data?.summary;
  const figures = summary
    ? [
        { label: "Low", value: formatCount(summary.lowCount), hint: "At or below the minimum" },
        { label: "Out of stock", value: formatCount(summary.outCount) },
        { label: "Levels set", value: formatCount(summary.levelsSetCount) },
      ]
    : undefined;
  const filtered = Boolean(q) || branchId !== ALL_BRANCHES;

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center" data-testid="low-filters">
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search medicine name or code" label="Search low stock" data-testid="low-search" />
        {branches.length > 1 && (
          <Select
            value={branchId}
            onValueChange={reset(setBranchId)}
            options={[{ value: ALL_BRANCHES, label: "All branches" }, ...branches.map((b) => ({ value: b.id, label: b.name }))]}
            className="sm:w-52"
            aria-label="Branch"
          />
        )}
        {tab === "low" && <Segmented aria-label="Show" value={view} onValueChange={(v) => reset(setView)(v as LowStockView)} options={LOW_VIEW_OPTIONS} />}
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
    </div>
  );

  const lowBody = low.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void low.refetch()} data-testid="low-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(low.error, "Couldn't load low stock.")}
    </Callout>
  ) : (
    <DataList
      items={list}
      getKey={(l) => `${l.itemId}-${l.branchId}`}
      columns={COLUMNS}
      stacked={stacked}
      loading={low.isPending}
      emptyTitle={emptyTitle(view, filtered, summary?.levelsSetCount ?? 0)}
      data-testid="low-list"
    />
  );

  return (
    <>
      <ReportPage
        {...header}
        actions={<div className="flex flex-wrap items-center gap-2">{header.actions}{tab === "low" ? <ExportButton permission={LOWSTOCK_VIEW} request={{ path: "/api/v1/stock/low-stock", query: { q, view, branchId: branchFilter }, fallbackName: "low-stock.csv" }} data-testid="low-stock-export" /> : undefined}</div>}
        filters={filters}
        figures={figures}
        footer={
          tab === "low" ? (
            <div className="flex flex-col gap-3">
              <Pagination page={page} size={LOW_STOCK_PAGE_SIZE} totalItems={low.data?.totalItems ?? 0} totalPages={low.data?.totalPages ?? 0} onPageChange={setPage} busy={low.isFetching} noun="medicines" />
              <p className="text-[12.5px] text-ink-3" data-testid="low-note">
                {SUGGESTION_NOTE}
              </p>
              <p className="text-[12.5px] text-ink-3" data-testid="low-not-built">
                {LOW_STOCK_NOT_BUILT}
              </p>
            </div>
          ) : undefined
        }
      >
        <Tabs
          value={tab}
          onValueChange={(t) => {
            setTab(t);
            setPage(0);
          }}
        >
          <TabsList aria-label="Low stock sections">
            <TabsTrigger value="low" data-testid="tab-low">Low stock</TabsTrigger>
            <TabsTrigger value="levels" data-testid="tab-levels">Reorder levels</TabsTrigger>
          </TabsList>
          <TabsContent value="low">{lowBody}</TabsContent>
          <TabsContent value="levels">
            <ReorderLevelsPanel q={q} branchId={branchFilter} canManage={canManage} branches={branches} branchesNote={branchesNote} />
          </TabsContent>
        </Tabs>
      </ReportPage>
      <FormSheet open={adding} title="Set reorder level" onClose={() => setAdding(false)}>
        <ReorderLevelForm branches={branches} branchesNote={branchesNote} onDone={() => setAdding(false)} />
      </FormSheet>
    </>
  );
}

function emptyTitle(view: LowStockView, filtered: boolean, levelsSet: number): string {
  if (filtered) return "No medicines match.";
  if (levelsSet === 0) return "No reorder levels are set yet. Set a level for a medicine to see it here when it runs low.";
  if (view === "OUT") return "Nothing is out of stock.";
  if (view === "ALL") return "No reorder levels are set yet.";
  return "Nothing is low. Every medicine with a reorder level is above it.";
}

export function StateBadge({ state }: { state: string | undefined }) {
  const b = lowStateBadge(state);
  return <Badge tint={b.tint}>{b.label}</Badge>;
}

const COLUMNS: DataColumn<LowStockLine>[] = [
  {
    id: "item",
    header: "Medicine",
    track: "minmax(0,2fr)",
    cell: (l) => (
      <>
        <span className="block truncate text-[13.5px] font-medium text-ink">{l.itemName}</span>
        <span className="block font-mono text-[12px] text-ink-3">{l.itemCode}</span>
      </>
    ),
  },
  { id: "branch", header: "Branch", track: "minmax(0,1fr)", className: "truncate text-ink-2", cell: (l) => l.branchName },
  { id: "state", header: "State", track: "120px", cell: (l) => <StateBadge state={l.state} /> },
  { id: "onHand", header: "On hand", track: "90px", className: "text-right tabular-nums", cell: (l) => formatQty(l.onHandQty) || "0" },
  { id: "min", header: "Minimum", track: "90px", className: "text-right tabular-nums text-ink-2", cell: (l) => formatQty(l.minQty) || "0" },
  { id: "suggested", header: "Suggested order", track: "130px", className: "text-right tabular-nums", cell: (l) => <span className={l.suggestedOrderQty ? "font-medium text-ink" : "text-ink-3"}>{suggestedText(l.suggestedOrderQty)}</span> },
];

function stacked(l: LowStockLine) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{l.itemName}</span>
        <StateBadge state={l.state} />
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
        <span className="font-mono">{l.itemCode}</span>
        <span>{l.branchName}</span>
        <span className="tabular-nums">
          {formatQty(l.onHandQty) || "0"} on hand, minimum {formatQty(l.minQty) || "0"}
        </span>
      </span>
      <span className="text-[12.5px] tabular-nums text-ink-2">Suggested order: {suggestedText(l.suggestedOrderQty)}</span>
    </>
  );
}
