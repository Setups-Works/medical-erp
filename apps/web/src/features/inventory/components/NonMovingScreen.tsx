"use client";

import { useState } from "react";
import type { NonMovingRow } from "@marunthagam/api-client";
import { Badge, Callout, DataList, Field, Input, Pagination, ReportPage, SearchInput, Segmented, Select, formatCount, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { nonMovingThresholds } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { NON_MOVING_PAGE_SIZE, useNonMoving, useRackBranches } from "../queries";
import { formatQty, isSearchTooShort } from "../utils";

const PERMISSION = "inventory.nonmoving.view";
const ANY = "ALL";
const CLASS_OPTIONS = [{ value: ANY, label: "Dead and slow" }, { value: "DEAD", label: "Dead" }, { value: "SLOW", label: "Slow" }];

/**
 * Non-moving stock (/inventory/non-moving, INV-13): what sits on the shelf and is not selling, with what it cost. Dead = no sale
 * for the set number of days (and held that long); slow = at the recent rate it would last longer than the set days of cover.
 * The two thresholds start at the tenant's configuration and can be tried here. The CSV needs the same permission. The API
 * limits rows to the branches the person works at and checks every call.
 */
export function NonMovingScreen({ deadOnly = false }: { deadOnly?: boolean } = {}) {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [cls, setCls] = useState(ANY);
  const [branchId, setBranchId] = useState(ANY);
  const [deadDays, setDeadDays] = useState("");
  const [coverDays, setCoverDays] = useState("");
  const [page, setPage] = useState(0);
  const thresholds = nonMovingThresholds.safeParse({ deadDays, coverDays });
  const fieldErrors = thresholds.success ? {} : Object.fromEntries(thresholds.error.issues.map((i) => [String(i.path[0]), i.message]));
  const filter = { q, class: deadOnly ? "DEAD" : cls === ANY ? undefined : cls, branchId: branchId === ANY ? undefined : branchId, deadDays: fieldErrors.deadDays ? undefined : deadDays || undefined, coverDays: fieldErrors.coverDays ? undefined : coverDays || undefined };
  const list = useNonMoving(filter, page);
  const team = useRackBranches();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(PERMISSION);
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const header = deadOnly
    ? { eyebrow: "Reports", title: "Dead stock report", description: "Stock with no sale for the set number of days, and what it cost." }
    : { eyebrow: "Inventory", title: "Non-moving stock", description: "Stock that is not selling, and what it cost." };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see non-moving stock. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const d = list.data;
  const deadFigure = d ? { label: "Dead stock", value: formatMoney(d.dead?.value), hint: `${formatCount(d.dead?.rows ?? 0)} lines, no sale in ${d.deadDays} days` } : undefined;
  const slowFigure = d ? { label: "Slow stock", value: formatMoney(d.slow?.value), hint: `${formatCount(d.slow?.rows ?? 0)} lines, more than ${d.slowCoverDays} days of cover` } : undefined;
  const figures = deadFigure && slowFigure ? (deadOnly ? [deadFigure] : [deadFigure, slowFigure]) : undefined;
  const filtered = Boolean(q) || (!deadOnly && cls !== ANY) || branchId !== ANY;

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center" data-testid="nm-filters">
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search medicine name or code" label="Search non-moving stock" data-testid="nm-search" />
        {(team.data?.branches?.length ?? 0) > 1 && (
          <Select value={branchId} onValueChange={reset(setBranchId)} options={[{ value: ANY, label: "All branches" }, ...(team.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))]} className="sm:w-52" aria-label="Branch" />
        )}
        {!deadOnly && <Segmented aria-label="Show" value={cls} onValueChange={reset(setCls)} options={CLASS_OPTIONS} />}
      </div>
      <div className="flex flex-col gap-2 sm:flex-row sm:items-start">
        <Field label="Days without a sale" hint={d ? `Now ${d.deadDays}` : undefined} error={fieldErrors.deadDays}>
          <Input inputMode="numeric" className="sm:w-32" value={deadDays} placeholder={d ? String(d.deadDays) : ""} onChange={(e) => reset(setDeadDays)(e.target.value)} data-testid="nm-dead-days" />
        </Field>
        <Field label="Days of cover" hint={d ? `Now ${d.slowCoverDays}` : undefined} error={fieldErrors.coverDays}>
          <Input inputMode="numeric" className="sm:w-32" value={coverDays} placeholder={d ? String(d.slowCoverDays) : ""} onChange={(e) => reset(setCoverDays)(e.target.value)} data-testid="nm-cover-days" />
        </Field>
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
    </div>
  );

  return (
    <ReportPage
      {...header}
      actions={<ExportButton permission={PERMISSION} request={{ path: "/api/v1/stock/non-moving", query: filter, fallbackName: "non-moving-stock.csv" }} data-testid="nm-export" />}
      filters={filters}
      figures={figures}
      footer={<Pagination page={page} size={NON_MOVING_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="lines" />}
    >
      {list.isError ? (
        <Callout tone="critical">{problemMessage(list.error, "Couldn’t load non-moving stock.")}</Callout>
      ) : (
        <DataList items={d?.items ?? []} getKey={(r) => `${r.itemId}-${r.branchId}`} columns={COLUMNS} stacked={stacked} loading={list.isPending} emptyTitle={filtered ? "No stock matches." : "Nothing is sitting unsold. Every medicine in stock is selling."} data-testid="nm-list" />
      )}
    </ReportPage>
  );
}

function ClassBadge({ value }: { value: string | undefined }) {
  return value === "DEAD" ? <Badge tint="red">Dead</Badge> : <Badge tint="amber">Slow</Badge>;
}

const lastSale = (r: NonMovingRow) => (r.lastSale ? `${formatDate(r.lastSale)} (${r.daysSinceLastSale} days ago)` : "Never sold");
const cover = (r: NonMovingRow) => (r.daysOfCover ? `${r.daysOfCover} days` : "No sales");

const COLUMNS: DataColumn<NonMovingRow>[] = [
  { id: "item", header: "Medicine", track: "minmax(0,2fr)", cell: (r) => (<><span className="block truncate text-[13.5px] font-medium text-ink">{r.itemName}</span><span className="block font-mono text-[12px] text-ink-3">{r.itemCode}</span></>) },
  { id: "branch", header: "Branch", track: "minmax(0,1fr)", className: "truncate text-ink-2", cell: (r) => r.branchName },
  { id: "class", header: "Class", track: "90px", cell: (r) => <ClassBadge value={r.classification} /> },
  { id: "onHand", header: "On hand", track: "90px", className: "text-right tabular-nums", cell: (r) => formatQty(r.onHand) || "0" },
  { id: "value", header: "Value", track: "120px", className: "text-right tabular-nums font-medium", cell: (r) => formatMoney(r.value) },
  { id: "last", header: "Last sale", track: "minmax(0,1.2fr)", className: "text-ink-2", cell: lastSale },
  { id: "cover", header: "Cover", track: "100px", className: "text-right tabular-nums text-ink-2", cell: cover },
];

function stacked(r: NonMovingRow) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{r.itemName}</span>
        <ClassBadge value={r.classification} />
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
        <span className="font-mono">{r.itemCode}</span>
        <span>{r.branchName}</span>
        <span className="tabular-nums">{formatQty(r.onHand) || "0"} on hand, {formatMoney(r.value)}</span>
      </span>
      <span className="text-[12.5px] text-ink-2">Last sale: {lastSale(r)}. Cover: {cover(r)}.</span>
    </>
  );
}
