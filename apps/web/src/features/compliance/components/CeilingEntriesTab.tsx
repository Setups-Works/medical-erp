"use client";

import { useState } from "react";
import type { CeilingEntry } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Pagination, SearchInput, Segmented, formatDate, type DataColumn } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { CEILING_PAGE_SIZE, useCeilingPrices } from "../queries";
import { CEILING_EMPTY, MIN_SEARCH, ceilingSearchTerm, entryStatus, formatPrice, periodText } from "../utils";
import { CeilingDetails } from "./CeilingDetails";
import { CeilingPriceForm } from "./CeilingPriceForm";

type Status = "ALL" | "ACTIVE" | "OTHER";
const STATUS_OPTIONS = [
  { value: "ALL", label: "All" },
  { value: "ACTIVE", label: "In force" },
  { value: "OTHER", label: "Ended or not started" },
] as const;

/**
 * The ceiling price list: search by medicine or notification number, filter by in force or not, add an entry in a
 * drawer, open one to see its details and end it. Server data only through the queries; the API checks permissions.
 */
export function CeilingEntriesTab({ canManage }: { canManage: boolean }) {
  const [search, setSearch] = useState("");
  const q = ceilingSearchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState<Status>("ALL");
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  const [selected, setSelected] = useState<CeilingEntry | null>(null);
  const filter = { q, active: status === "ALL" ? undefined : status === "ACTIVE" };
  const entries = useCeilingPrices(filter, page, true);
  const summary = entries.data?.summary;
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const filtered = Boolean(q) || status !== "ALL";

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-col gap-2">
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
          <SearchInput
            value={search}
            onChange={(v) => {
              setSearch(v);
              setPage(0);
            }}
            placeholder="Medicine or notification number"
            label="Search ceiling prices"
            data-testid="ceiling-search"
          />
          <Segmented
            aria-label="Status"
            value={status}
            onValueChange={(v) => {
              setStatus(v as Status);
              setPage(0);
            }}
            options={STATUS_OPTIONS}
          />
          {canManage && (
            <Button className="sm:ml-auto" onClick={() => setAdding(true)} data-testid="ceiling-add">
              Add entry
            </Button>
          )}
        </div>
        {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} characters to search.</p>}
        {summary && (
          <p className="text-[12.5px] text-ink-3" data-testid="ceiling-summary">
            {summary.activeCount} in force · {summary.upcomingCount} not started · {summary.endedCount} ended
          </p>
        )}
      </div>

      {entries.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void entries.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(entries.error, "Couldn't load the ceiling prices.")}
        </Callout>
      ) : (
        <DataList
          items={entries.data?.items ?? []}
          getKey={(e) => e.id ?? ""}
          columns={COLUMNS}
          stacked={stacked}
          onSelect={setSelected}
          selectedKey={selected?.id}
          loading={entries.isPending}
          emptyTitle={filtered ? "No ceiling prices match." : CEILING_EMPTY}
          data-testid="ceiling-list"
        />
      )}
      <Pagination page={page} size={CEILING_PAGE_SIZE} totalItems={entries.data?.totalItems ?? 0} totalPages={entries.data?.totalPages ?? 0} onPageChange={setPage} busy={entries.isFetching} noun="ceiling prices" />

      <FormSheet open={adding} title="Add ceiling price" onClose={() => setAdding(false)}>
        <CeilingPriceForm onDone={() => setAdding(false)} />
      </FormSheet>
      <CeilingDetails entry={selected} canManage={canManage} onClose={() => setSelected(null)} onChanged={setSelected} />
    </div>
  );
}

const statusBadge = (e: CeilingEntry) => {
  const s = entryStatus(e);
  return <Badge tint={s.tint}>{s.label}</Badge>;
};

const COLUMNS: DataColumn<CeilingEntry>[] = [
  { id: "medicine", header: "Medicine", track: "minmax(0,2fr)", cell: (e) => <span className="block truncate font-medium text-ink">{e.itemName}</span> },
  { id: "price", header: "Ceiling price", track: "minmax(0,1fr)", cell: (e) => <span className="font-mono tabular-nums">{formatPrice(e.ceilingPrice)}</span> },
  { id: "period", header: "Applies", track: "minmax(0,1.4fr)", cell: (e) => <span className="truncate">{periodText(e, formatDate)}</span> },
  { id: "notification", header: "Notification", track: "minmax(0,1.2fr)", cell: (e) => <span className="block truncate">{e.notificationNo}</span> },
  { id: "status", header: "Status", track: "110px", cell: statusBadge },
];

const stacked = (e: CeilingEntry) => (
  <span className="flex min-w-0 flex-col gap-0.5">
    <span className="flex min-w-0 flex-wrap items-center gap-2">
      <span className="truncate font-medium text-ink">{e.itemName}</span>
      {statusBadge(e)}
    </span>
    <span className="text-[12.5px] text-ink-3">
      <span className="font-mono tabular-nums">{formatPrice(e.ceilingPrice)}</span> · {periodText(e, formatDate)}
    </span>
    <span className="truncate text-[12.5px] text-ink-3">{e.notificationNo}</span>
  </span>
);
