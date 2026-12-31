"use client";

import Link from "next/link";
import { useState } from "react";
import type { ExpiryBatch } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Field, Pagination, ReportPage, SearchInput, Select, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { NEW_RETURN_HREF } from "@/features/returns/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { EXPIRY_PAGE_SIZE, useExpiry, useStockBranches } from "../queries";
import { ANY, EXPIRED_WINDOW, EXPIRY_PERMISSION, NEW_ADJUSTMENT_HREF, batchStatusBadge, batchValueText, countText, daysPastExpiryText, formatQty, isSearchTooShort, stockSearchHref } from "../utils";

const EXPIRY_RETURN_HREF = `${NEW_RETURN_HREF}?type=expiry`;

/**
 * Expired stock (/inventory/expired, RPT-05): batches that still have stock but are past their expiry date, most overdue
 * first, with the quantity and value sitting on the shelves. Filters: search (medicine, code or batch no) and branch.
 * "Return to supplier" opens the expiry return (returns.purchase.manage) and "Write off stock" a stock adjustment
 * (inventory.adjustment.create); each picks its batches itself. Not built: expired stock by supplier (a batch does not
 * record its supplier yet) and the block on selling expired stock (INV-04, no billing yet). Read-only; needs
 * inventory.stock.view. Keyboard: "/" focuses search, Esc clears it.
 */
export function ExpiredStockScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [branchId, setBranchId] = useState<string>(ANY);
  const [page, setPage] = useState(0);
  const branches = useStockBranches();
  const expired = useExpiry({ window: EXPIRED_WINDOW, q, branchId: branchId === ANY ? undefined : branchId }, page);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(EXPIRY_PERMISSION);

  const canReturn = permissions.has("returns.purchase.manage");
  const canWriteOff = permissions.has("inventory.adjustment.create");
  const header = {
    eyebrow: "Inventory",
    title: "Expired stock",
    description: "Stock that is past its expiry date and still on your shelves.",
    actions:
      canReturn || canWriteOff ? (
        <span className="flex flex-wrap gap-2">
          {canReturn && (
            <Link href={EXPIRY_RETURN_HREF} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="expired-return">
              Return to supplier
            </Link>
          )}
          {canWriteOff && (
            <Link href={NEW_ADJUSTMENT_HREF} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="expired-writeoff">
              Write off stock
            </Link>
          )}
        </span>
      ) : undefined,
  };

  if (denied) {
    return (
      <ReportPage {...header} actions={undefined}>
        <Callout tone="warning">You don&rsquo;t have permission to see stock. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  // Every filter change starts again from the first page.
  const reset = (set: (v: string) => void) => (v: string) => {
    set(v);
    setPage(0);
  };
  const data = expired.data;
  const summary = data?.summary?.find((s) => s.window === EXPIRED_WINDOW);
  const branchOptions = [{ value: ANY, label: "All branches" }, ...(branches.data ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];
  const filtered = Boolean(q) || branchId !== ANY;
  const figures = summary
    ? [
        { label: "Expired batches", value: countText(summary.batchCount) },
        { label: "Quantity on hand", value: formatQty(summary.qty) || "0" },
        { label: "Value", value: summary.value ? formatMoney(summary.value) : <span className="text-[15px] text-ink-3">No cost recorded</span>, hint: "At landed cost (rule to be confirmed)" },
      ]
    : undefined;

  const filters = (
    <div className="flex flex-col gap-3" data-testid="expired-filters">
      <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search medicine, code or batch no" label="Search expired stock" data-testid="expired-search" />
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
      <div className="sm:max-w-[270px]">
        <Field label="Branch">
          <Select value={branchId} onValueChange={reset(setBranchId)} options={branchOptions} disabled={branches.isPending || branches.isError} />
        </Field>
      </div>
    </div>
  );

  const body = expired.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void expired.refetch()} data-testid="expired-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(expired.error, "Couldn't load the expired stock.")}
    </Callout>
  ) : (
    <DataList
      items={data?.items ?? []}
      getKey={(b) => b.batchId ?? ""}
      columns={COLUMNS}
      stacked={stacked}
      loading={expired.isPending}
      emptyTitle={filtered ? "No batches match." : "No expired stock. Nothing on the shelves is past its date."}
      data-testid="expired-list"
    />
  );

  return (
    <ReportPage
      {...header}
      actions={<div className="flex flex-wrap items-center gap-2">{header.actions}<ExportButton permission={EXPIRY_PERMISSION} request={{ path: "/api/v1/stock/expiry", query: { window: EXPIRED_WINDOW, q, branchId: branchId === ANY ? undefined : branchId }, fallbackName: "stock-expiry-expired.csv" }} data-testid="expired-export" /></div>}
      filters={filters}
      figures={figures}
      footer={
        <div className="flex flex-col gap-3">
          <Pagination page={page} size={EXPIRY_PAGE_SIZE} totalItems={data?.totalItems ?? 0} totalPages={data?.totalPages ?? 0} onPageChange={setPage} busy={expired.isFetching} noun="batches" />
          <p className="text-[12.5px] text-ink-3" data-testid="expired-not-built">
            See it by supplier in the <Link href="/reports/expiry/" className="underline underline-offset-2 hover:text-ink">Expiry report</Link>. Returning or writing off here does not move stock until the return is posted or the adjustment approved.
          </p>
        </div>
      }
    >
      <div data-testid="expired-stock">{body}</div>
    </ReportPage>
  );
}

function MedicineCell({ batch }: { batch: ExpiryBatch }) {
  return (
    <>
      <Link href={stockSearchHref(batch.itemCode)} className="block truncate text-[13.5px] font-medium text-ink underline-offset-2 hover:underline">
        {batch.itemName}
      </Link>
      <span className="block truncate text-[12px] text-ink-3">
        <span className="font-mono">{batch.itemCode}</span>
        {batch.branchName ? ` · ${batch.branchName}` : ""}
      </span>
    </>
  );
}

function ExpiredCell({ batch }: { batch: ExpiryBatch }) {
  const status = batchStatusBadge(batch.status);
  return (
    <>
      <span className="flex flex-wrap items-center gap-2">
        <span className="tabular-nums text-ink-2">{batch.expiryDate ? formatDate(batch.expiryDate) : ""}</span>
        {status && <Badge tint={status.tint}>{status.label}</Badge>}
      </span>
      <span className="block text-[12px] text-ink-3">{daysPastExpiryText(batch.daysToExpiry)}</span>
    </>
  );
}

const COLUMNS: DataColumn<ExpiryBatch>[] = [
  { id: "item", header: "Medicine", track: "minmax(0,2fr)", cell: (b) => <MedicineCell batch={b} /> },
  { id: "batch", header: "Batch", track: "110px", className: "font-mono text-[13px]", cell: (b) => b.batchNo },
  { id: "expired", header: "Expired on", track: "minmax(0,1.4fr)", cell: (b) => <ExpiredCell batch={b} /> },
  { id: "qty", header: "On hand", track: "90px", className: "text-right tabular-nums", cell: (b) => formatQty(b.qty) },
  { id: "value", header: "Value", track: "130px", className: "text-right tabular-nums", cell: (b) => <span className={b.value ? undefined : "text-ink-3"}>{batchValueText(b.value)}</span> },
];

function stacked(b: ExpiryBatch) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1">
          <MedicineCell batch={b} />
        </span>
        <span className="shrink-0 text-[13px] tabular-nums text-ink">{formatQty(b.qty)} on hand</span>
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
        <span>
          Batch <span className="font-mono">{b.batchNo}</span>
        </span>
        <span className="tabular-nums">{batchValueText(b.value)}</span>
      </span>
      <ExpiredCell batch={b} />
    </>
  );
}
