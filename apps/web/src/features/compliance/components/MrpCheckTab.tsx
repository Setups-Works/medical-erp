"use client";

import { useState } from "react";
import type { CeilingBatchResult } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Pagination, Segmented, formatDate, type DataColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { MRP_PAGE_SIZE, useMrpCheck, type MrpStatus } from "../queries";
import { MRP_EMPTY, formatPrice, mrpResult } from "../utils";

type Filter = "ALL" | MrpStatus;
const FILTERS = [
  { value: "ALL", label: "All" },
  { value: "OVER", label: "Over" },
  { value: "WITHIN", label: "Within" },
  { value: "NO_RATE", label: "No GST rate" },
] as const;

/**
 * MRP check results: each batch in stock of a medicine whose ceiling price is in force today, with its MRP, the MRP
 * without GST, the ceiling and how far it is over. "No GST rate" means the medicine has no HSN rate today, so nothing is
 * worked out (never guessed). Advisory only: nothing here blocks a purchase or a sale. From 768 px it is a table; on a
 * phone each batch is two lines, so the page never scrolls sideways.
 */
export function MrpCheckTab() {
  const [filter, setFilter] = useState<Filter>("ALL");
  const [page, setPage] = useState(0);
  const results = useMrpCheck(filter === "ALL" ? undefined : filter, page, true);
  const summary = results.data?.summary;

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-col gap-2">
        <Segmented
          aria-label="Result"
          value={filter}
          onValueChange={(v) => {
            setFilter(v as Filter);
            setPage(0);
          }}
          options={FILTERS}
        />
        {summary && (
          <p className="text-[12.5px] text-ink-3" data-testid="mrp-summary">
            {summary.overCount} over · {summary.withinCount} within · {summary.noRateCount} with no GST rate
          </p>
        )}
      </div>
      {results.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void results.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(results.error, "Couldn't load the MRP check.")}
        </Callout>
      ) : (
        <DataList
          items={results.data?.items ?? []}
          getKey={(r) => r.batchId ?? ""}
          columns={COLUMNS}
          stacked={stacked}
          loading={results.isPending}
          emptyTitle={filter === "ALL" ? MRP_EMPTY : "No batches with this result."}
          data-testid="mrp-list"
        />
      )}
      <Pagination page={page} size={MRP_PAGE_SIZE} totalItems={results.data?.totalItems ?? 0} totalPages={results.data?.totalPages ?? 0} onPageChange={setPage} busy={results.isFetching} noun="batches" />
    </div>
  );
}

const badge = (r: CeilingBatchResult) => {
  const m = mrpResult(r);
  return <Badge tint={m.tint}>{m.label}</Badge>;
};
const money = (v: string | undefined) => <span className="font-mono tabular-nums">{v ? formatPrice(v) : "—"}</span>;

const COLUMNS: DataColumn<CeilingBatchResult>[] = [
  {
    id: "item",
    header: "Medicine",
    track: "minmax(0,1.8fr)",
    cell: (r) => (
      <span className="flex min-w-0 flex-col">
        <span className="truncate font-medium text-ink">{r.itemName}</span>
        <span className="truncate text-[12.5px] text-ink-3">{r.branchName}</span>
      </span>
    ),
  },
  { id: "batch", header: "Batch", track: "minmax(0,1fr)", cell: (r) => <span className="block truncate font-mono">{r.batchNo}</span> },
  { id: "expiry", header: "Expiry", track: "minmax(0,0.9fr)", cell: (r) => <span className="truncate">{formatDate(r.expiryDate)}</span> },
  { id: "mrp", header: "MRP", track: "minmax(0,0.8fr)", cell: (r) => money(r.mrp), className: "text-right" },
  { id: "exgst", header: "MRP ex GST", track: "minmax(0,0.9fr)", cell: (r) => money(r.mrpExGst), className: "text-right" },
  { id: "ceiling", header: "Ceiling", track: "minmax(0,0.8fr)", cell: (r) => money(r.ceilingPrice), className: "text-right" },
  { id: "excess", header: "Excess", track: "minmax(0,0.8fr)", cell: (r) => money(r.excess), className: "text-right" },
  { id: "status", header: "Result", track: "120px", cell: badge },
];

const stacked = (r: CeilingBatchResult) => (
  <span className="flex min-w-0 flex-col gap-0.5">
    <span className="flex min-w-0 flex-wrap items-center gap-2">
      <span className="truncate font-medium text-ink">{r.itemName}</span>
      {badge(r)}
    </span>
    <span className="text-[12.5px] text-ink-3">
      Batch <span className="font-mono">{r.batchNo}</span> · expires {formatDate(r.expiryDate)} · {r.branchName}
    </span>
    <span className="text-[12.5px] text-ink-3">
      MRP {r.mrp ? formatPrice(r.mrp) : "—"} · ex GST {r.mrpExGst ? formatPrice(r.mrpExGst) : "—"} · ceiling {formatPrice(r.ceilingPrice)}
      {r.excess && r.result === "OVER" ? ` · over by ${formatPrice(r.excess)}` : ""}
    </span>
  </span>
);
