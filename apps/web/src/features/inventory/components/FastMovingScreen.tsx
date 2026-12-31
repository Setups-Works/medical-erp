"use client";

import { useState } from "react";
import type { FastMovingRow } from "@marunthagam/api-client";
import { Badge, Callout, DataList, DatePicker, Field, Pagination, ReportPage, SearchInput, Segmented, Select, formatCount, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { fastMovingPeriod } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { indiaToday } from "@/features/platform/utils";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { FAST_MOVING_PAGE_SIZE, useFastMoving, useRackBranches } from "../queries";
import { formatQty, isSearchTooShort } from "../utils";

const PERMISSION = "inventory.fastmoving.view";
const ANY = "ALL";
const CLASS_OPTIONS = [{ value: ANY, label: "All classes" }, { value: "A", label: "A" }, { value: "B", label: "B" }, { value: "C", label: "C" }];
const BASIS_OPTIONS = [{ value: "VALUE", label: "By value" }, { value: "VOLUME", label: "By volume" }];

/**
 * Fast-moving stock (/inventory/fast-moving, ANX-02): the medicines ranked by what was consumed in a period (sales less returns),
 * by value at landed cost or by volume, with the ABC class of each and the stock flow: opening + in - out = closing, per
 * medicine and as a value card. Medicines with nothing consumed are not ranked (see Non-moving stock). The API limits rows to
 * the branches the person works at; the CSV needs the same permission.
 */
export function FastMovingScreen() {
  const permissions = usePermissions();
  const today = indiaToday();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [cls, setCls] = useState(ANY);
  const [by, setBy] = useState("VALUE");
  const [branchId, setBranchId] = useState(ANY);
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const check = fastMovingPeriod(today).safeParse({ from, to });
  const errors = check.success ? {} : Object.fromEntries(check.error.issues.map((i) => [String(i.path[0]), i.message]));
  const filter = { q, by, class: cls === ANY ? undefined : cls, branchId: branchId === ANY ? undefined : branchId, from: from || undefined, to: to || undefined };
  const list = useFastMoving(filter, page, check.success);
  const team = useRackBranches();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(PERMISSION);
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const header = { eyebrow: "Inventory", title: "Fast-moving stock", description: "Which medicines carry the sales (ABC), and how the stock moved." };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the ABC ranking. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const d = list.data;
  const volume = d?.by === "VOLUME";
  const figures = d?.flow
    ? [
        { label: "Opening stock", value: formatMoney(d.flow.openingValue), hint: d.from ? `On ${formatDate(d.from)}` : undefined },
        { label: "In", value: formatMoney(d.flow.inValue), hint: "Received, returned in, adjusted up" },
        { label: "Out", value: formatMoney(d.flow.outValue), hint: "Sold, returned out, adjusted down" },
        { label: "Closing stock", value: formatMoney(d.flow.closingValue), hint: d.to ? `On ${formatDate(d.to)}` : undefined },
      ]
    : undefined;
  const filtered = Boolean(q) || cls !== ANY || branchId !== ANY;

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center" data-testid="fm-filters">
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search medicine name or code" label="Search ranking" data-testid="fm-search" />
        {(team.data?.branches?.length ?? 0) > 1 && (
          <Select value={branchId} onValueChange={reset(setBranchId)} options={[{ value: ANY, label: "All branches" }, ...(team.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))]} className="sm:w-52" aria-label="Branch" />
        )}
        <Segmented aria-label="Rank by" value={by} onValueChange={reset(setBy)} options={BASIS_OPTIONS} />
        <Select value={cls} onValueChange={reset(setCls)} options={CLASS_OPTIONS} className="sm:w-36" aria-label="Class" />
      </div>
      <div className="flex flex-col gap-2 sm:flex-row sm:items-start">
        <Field label="From" error={errors.from} hint={!from && d ? `Now ${formatDate(d.from)}` : undefined}>
          <DatePicker value={from} onChange={reset(setFrom)} max={today} />
        </Field>
        <Field label="To" error={errors.to} hint={!to && d ? `Now ${formatDate(d.to)}` : undefined}>
          <DatePicker value={to} onChange={reset(setTo)} max={today} />
        </Field>
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
    </div>
  );

  const cells = (r: FastMovingRow) => (volume ? `${formatQty(r.soldQty)} sold` : `${formatMoney(r.soldValue)} (${formatQty(r.soldQty)} sold)`);
  const columns: DataColumn<FastMovingRow>[] = [
    { id: "rank", header: "#", track: "48px", className: "tabular-nums text-ink-3", cell: (r) => r.rank },
    { id: "item", header: "Medicine", track: "minmax(0,2fr)", cell: (r) => (<><span className="block truncate text-[13.5px] font-medium text-ink">{r.itemName}</span><span className="block font-mono text-[12px] text-ink-3">{r.itemCode}</span></>) },
    { id: "abc", header: "Class", track: "70px", cell: (r) => <ClassBadge value={r.abc} /> },
    { id: "sold", header: volume ? "Sold" : "Sold value", track: "minmax(0,1.4fr)", className: "tabular-nums", cell: (r) => (volume ? formatQty(r.soldQty) : formatMoney(r.soldValue)) },
    { id: "share", header: "Share", track: "110px", className: "text-right tabular-nums text-ink-2", cell: (r) => `${r.share}% (${r.cumulativeShare}%)` },
    { id: "flow", header: "Opening + in - out = closing", track: "minmax(0,1.6fr)", className: "text-right tabular-nums text-ink-2", cell: (r) => `${formatQty(r.opening)} + ${formatQty(r.in)} - ${formatQty(r.out)} = ${formatQty(r.closing)}` },
  ];
  const stacked = (r: FastMovingRow) => (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="tabular-nums text-ink-3">#{r.rank}</span>
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{r.itemName}</span>
        <ClassBadge value={r.abc} />
      </span>
      <span className="text-[12px] text-ink-3">{cells(r)}, {r.share}% of the total ({r.cumulativeShare}% so far)</span>
      <span className="text-[12.5px] tabular-nums text-ink-2">{formatQty(r.opening)} + {formatQty(r.in)} - {formatQty(r.out)} = {formatQty(r.closing)}</span>
    </>
  );
  const classLine = d?.classes?.map((c) => `${c.abc}: ${formatCount(c.items ?? 0)}`).join(" · ");

  return (
    <ReportPage
      {...header}
      actions={<ExportButton permission={PERMISSION} disabled={!check.success} request={{ path: "/api/v1/stock/fast-moving", query: filter, fallbackName: "fast-moving-stock.csv" }} data-testid="fm-export" />}
      filters={filters}
      figures={figures}
      footer={
        <div className="flex flex-col gap-2">
          {classLine && <p className="text-[12.5px] text-ink-3" data-testid="fm-classes">{`Medicines per class: ${classLine}. A is the first ${d?.aPercent}% of the ${volume ? "volume" : "value"}, B up to ${d?.bPercent}%.`}</p>}
          <Pagination page={page} size={FAST_MOVING_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="medicines" />
        </div>
      }
    >
      {list.isError ? (
        <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the ranking.")}</Callout>
      ) : (
        <DataList items={d?.items ?? []} getKey={(r) => r.itemId ?? ""} columns={columns} stacked={stacked} loading={list.isPending && check.success} emptyTitle={filtered ? "No medicine matches." : "Nothing was sold in this period."} data-testid="fm-list" />
      )}
    </ReportPage>
  );
}

function ClassBadge({ value }: { value: string | undefined }) {
  return <Badge tint={value === "A" ? "green" : value === "B" ? "amber" : "slate"}>{value}</Badge>;
}
