"use client";

import { useState } from "react";
import type { LocationLine } from "@marunthagam/api-client";
import { Badge, Callout, DataList, Pagination, SearchInput, Select, formatCount, type DataColumn } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { isSearchTooShort } from "@/features/inventory/utils";
import { useStockBranches } from "@/features/inventory/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { LOCATION_PAGE_SIZE, useLocationStock, useWarehouses } from "../queries";
import { MoveStockForm } from "./MoveStockForm";

const ALL = "all";
const UNASSIGNED = "none";

/**
 * Stock by location (MKT-06): what each warehouse of a branch holds, and where stock that was never moved still sits
 * ("not assigned"). Picking a row opens the move form for people who may move stock (inventory.location.manage); the API
 * checks every call. A move changes no branch total: it writes two ledger rows that cancel out.
 */
export function LocationStockSection() {
  const permissions = usePermissions();
  const canView = permissions.has("inventory.stock.view");
  const canMove = permissions.has("inventory.location.manage");
  const [branchId, setBranchId] = useState(ALL);
  const [where, setWhere] = useState(ALL);
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(0);
  const [moving, setMoving] = useState<LocationLine | null>(null);
  const branches = useStockBranches();
  const warehouses = useWarehouses({}, canView);
  const q = search.trim().length >= 2 ? search.trim() : undefined;
  const filter = { branchId: branchId === ALL ? undefined : branchId, warehouseId: where !== ALL && where !== UNASSIGNED ? where : undefined, unassigned: where === UNASSIGNED || undefined, q };
  const stock = useLocationStock(filter, page, canView);
  if (!canView) return null;

  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const branchOptions = [{ value: ALL, label: "All branches" }, ...(branches.data ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];
  const placeOptions = [
    { value: ALL, label: "Every location" },
    { value: UNASSIGNED, label: "Not assigned to a warehouse" },
    ...(warehouses.data ?? []).filter((w) => branchId === ALL || w.branchId === branchId).map((w) => ({ value: w.id ?? "", label: `${w.name}${w.branchName ? ` · ${w.branchName}` : ""}` })),
  ];
  const totals = stock.data?.totals ?? [];

  return (
    <section className="flex flex-col gap-3" aria-labelledby="location-stock-title" data-testid="location-stock">
      <div>
        <h2 id="location-stock-title" className="text-[15px] font-semibold text-ink">
          Stock by location
        </h2>
        <p className="text-[12.5px] text-ink-3">What each warehouse holds. Stock you never moved is shown as not assigned.{canMove ? " Pick a row to move it to another warehouse of the same branch." : ""}</p>
      </div>
      <div className="flex flex-wrap items-center gap-2">
        <div className="w-48">
          <Select aria-label="Branch" value={branchId} onValueChange={(v) => { reset(setBranchId)(v); setWhere(ALL); }} options={branchOptions} />
        </div>
        <div className="w-60">
          <Select aria-label="Location" value={where} onValueChange={reset(setWhere)} options={placeOptions} />
        </div>
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search medicine or batch" label="Search stock by location" data-testid="location-search" />
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
      {totals.length > 0 && (
        <ul className="flex flex-wrap gap-2" aria-label="Totals per location" data-testid="location-totals">
          {totals.map((t) => (
            <li key={t.warehouseId ?? UNASSIGNED} className="rounded-ctl px-2.5 py-1 text-[12.5px] text-ink-2 shadow-[inset_0_0_0_1px_var(--line)]">
              {t.warehouseName ?? "Not assigned"}: <span className="font-mono text-ink">{t.qty}</span> <span className="text-ink-3">({formatCount(t.batches ?? 0)} batches)</span>
            </li>
          ))}
        </ul>
      )}
      {stock.isError ? (
        <Callout tone="critical">{problemMessage(stock.error, "Couldn't load the stock by location.")}</Callout>
      ) : (
        <DataList
          items={stock.data?.items ?? []}
          getKey={(l) => `${l.batchId}:${l.warehouseId ?? UNASSIGNED}`}
          columns={COLUMNS}
          stacked={stacked}
          onSelect={canMove ? setMoving : undefined}
          loading={stock.isPending}
          emptyTitle={q || where !== ALL || branchId !== ALL ? "No stock matches." : "No stock yet. Receive or count stock first."}
          data-testid="location-stock-list"
        />
      )}
      <Pagination page={page} size={LOCATION_PAGE_SIZE} totalItems={stock.data?.totalItems ?? 0} totalPages={stock.data?.totalPages ?? 0} onPageChange={setPage} busy={stock.isFetching} noun="lines" />
      <FormSheet open={moving !== null} title="Move stock" onClose={() => setMoving(null)}>
        {moving && <MoveStockForm line={moving} warehouses={warehouses.data ?? []} onDone={() => setMoving(null)} />}
      </FormSheet>
    </section>
  );
}

const COLUMNS: DataColumn<LocationLine>[] = [
  { id: "item", header: "Medicine", track: "minmax(0,2fr)", cell: (l) => <span className="block truncate text-[13.5px] text-ink">{l.itemName}</span> },
  { id: "batch", header: "Batch", track: "minmax(0,1fr)", className: "font-mono text-[13px] text-ink-2", cell: (l) => l.batchNo },
  { id: "branch", header: "Branch", track: "minmax(0,1fr)", className: "truncate text-ink-2", cell: (l) => l.branchName },
  { id: "where", header: "Location", track: "minmax(0,1.4fr)", cell: (l) => <Where l={l} /> },
  { id: "qty", header: "Quantity", track: "110px", className: "text-right font-mono tabular-nums", cell: (l) => l.qty },
];

function Where({ l }: { l: LocationLine }) {
  return (
    <span className="flex items-center gap-2 text-[13.5px] text-ink">
      {l.warehouseName ?? <span className="text-ink-3">Not assigned</span>}
      {l.coldRoom && <Badge tint="blue">Cold room</Badge>}
    </span>
  );
}

function stacked(l: LocationLine) {
  return (
    <>
      <span className="text-[13.5px] text-ink">{l.itemName}</span>
      <span className="text-[12.5px] text-ink-3">
        Batch {l.batchNo} · {l.branchName} · {l.warehouseName ?? "Not assigned"}
      </span>
      <span className="font-mono text-[13px] text-ink">{l.qty}</span>
    </>
  );
}
