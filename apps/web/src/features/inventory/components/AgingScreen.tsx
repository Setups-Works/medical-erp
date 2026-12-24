"use client";

import { useState } from "react";
import type { AgingRow } from "@marunthagam/api-client";
import { Callout, DataList, Pagination, ReportPage, SearchInput, Segmented, Select, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { AGING_PAGE_SIZE, useAging, useRackBranches } from "../queries";
import { formatQty, isSearchTooShort } from "../utils";

const PERMISSION = "inventory.aging.view";
const ANY = "ALL";
const BASIS_OPTIONS = [{ value: "INWARD", label: "By inward date" }, { value: "EXPIRY", label: "By expiry" }];

/**
 * Stock aging (/inventory/aging, INV-16): what is on hand grouped by how long it has been here (inward date) or how long it has
 * left (expiry), with the value at cost in each bucket. The bucket edges come from the API's configuration. The totals strip counts
 * every medicine that matches the search and branch; the list shows each medicine's value per bucket. The API limits rows to the
 * branches the person works at; the CSV needs the same permission.
 */
export function AgingScreen({ report = false }: { report?: boolean } = {}) {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [basis, setBasis] = useState("INWARD");
  const [branchId, setBranchId] = useState(ANY);
  const [page, setPage] = useState(0);
  const filter = { q, basis, branchId: branchId === ANY ? undefined : branchId };
  const list = useAging(filter, page);
  const team = useRackBranches();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(PERMISSION);
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const header = { eyebrow: report ? "Reports" : "Inventory", title: report ? "Stock aging report" : "Stock aging", description: "How old the stock is, or how soon it expires, and what it cost." };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see stock aging. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const d = list.data;
  const buckets = d?.buckets ?? [];
  const figures = d ? buckets.map((b) => ({ label: b.label ?? "", value: formatMoney(b.value), hint: `${b.batches} batches` })) : undefined;
  const valueIn = (r: AgingRow, index: number) => r.cells?.find((c) => c.index === index)?.value;
  const filtered = Boolean(q) || branchId !== ANY;

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center" data-testid="aging-filters">
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search medicine name or code" label="Search stock aging" data-testid="aging-search" />
        {(team.data?.branches?.length ?? 0) > 1 && (
          <Select value={branchId} onValueChange={reset(setBranchId)} options={[{ value: ANY, label: "All branches" }, ...(team.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))]} className="sm:w-52" aria-label="Branch" />
        )}
        <Segmented aria-label="Age by" value={basis} onValueChange={reset(setBasis)} options={BASIS_OPTIONS} />
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
    </div>
  );

  const columns: DataColumn<AgingRow>[] = [
    { id: "item", header: "Medicine", track: "minmax(0,2fr)", cell: (r) => (<><span className="block truncate text-[13.5px] font-medium text-ink">{r.itemName}</span><span className="block font-mono text-[12px] text-ink-3">{r.itemCode}</span></>) },
    { id: "qty", header: "On hand", track: "90px", className: "text-right tabular-nums", cell: (r) => formatQty(r.qty) || "0" },
    { id: "value", header: "Value", track: "110px", className: "text-right tabular-nums font-medium", cell: (r) => formatMoney(r.value) },
    ...buckets.map<DataColumn<AgingRow>>((b) => ({ id: `b${b.index}`, header: b.label ?? "", track: "minmax(0,1fr)", className: "text-right tabular-nums text-ink-2", cell: (r) => valueIn(r, b.index ?? 0) ? formatMoney(valueIn(r, b.index ?? 0)) : "–" })),
  ];
  const stacked = (r: AgingRow) => (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{r.itemName}</span>
        <span className="tabular-nums text-[13px] font-medium text-ink">{formatMoney(r.value)}</span>
      </span>
      <span className="text-[12px] text-ink-3">{formatQty(r.qty) || "0"} on hand</span>
      <span className="flex flex-col gap-0.5 text-[12.5px] tabular-nums text-ink-2">
        {(r.cells ?? []).map((c) => (
          <span key={c.index}>{buckets.find((b) => b.index === c.index)?.label}: {formatMoney(c.value)}</span>
        ))}
      </span>
    </>
  );

  return (
    <ReportPage
      {...header}
      actions={<ExportButton permission={PERMISSION} request={{ path: "/api/v1/stock/aging", query: filter, fallbackName: "stock-aging.csv" }} data-testid="aging-export" />}
      filters={filters}
      figures={figures}
      footer={
        <div className="flex flex-col gap-2">
          {d?.asOn && <p className="text-[12.5px] text-ink-3">As on {formatDate(d.asOn)}. Value is quantity at landed cost; recalled batches are left out.</p>}
          <Pagination page={page} size={AGING_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="medicines" />
        </div>
      }
    >
      {list.isError ? (
        <Callout tone="critical">{problemMessage(list.error, "Couldn’t load stock aging.")}</Callout>
      ) : (
        <DataList items={d?.items ?? []} getKey={(r) => r.itemId ?? ""} columns={columns} stacked={stacked} loading={list.isPending} emptyTitle={filtered ? "No stock matches." : "There is no stock on hand."} data-testid="aging-list" />
      )}
    </ReportPage>
  );
}
