"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import type { ExpiryAction, ExpiryBatch, ExpirySummary } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, DataList, Pagination, ReportPage, SearchInput, Segmented, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { EXPIRY_PAGE_SIZE, useExpiry } from "../queries";
import { EXPIRED_WINDOW, EXPIRY_PERMISSION, actionHref, actionLabel, batchValueText, countText, expiryRowTone, formatQty, isSearchTooShort, stockSearchHref, windowKeys, windowLabel, windowNote } from "../utils";

/**
 * Expiry dashboard (/inventory/expiry, INV-05): batches with stock that expire within a window (the windows come from the
 * API) or are already expired, with a count and value per window. The actions on expiring stock (return to supplier,
 * discount, transfer) open the page that does each. Read-only; needs
 * inventory.stock.view. Keyboard: "/" focuses search, Esc clears it, the window choice is a radio group (arrow keys).
 */
export function ExpiryScreen() {
  const permissions = usePermissions();
  const [window, setWindow] = useState<string | undefined>(undefined);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const expiry = useExpiry({ window, q }, page);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(EXPIRY_PERMISSION);

  const header = { eyebrow: "Inventory", title: "Expiry dashboard", description: "Stock that is about to expire or already has, batch by batch." };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see stock. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const data = expiry.data;
  const active = data?.window ?? window ?? "";
  const summaryOf = (w: string): ExpirySummary | undefined => data?.summary?.find((s) => s.window === w);
  const options = data ? windowKeys(data.windows).map((w) => ({ value: w, label: `${windowLabel(w)} (${countText(summaryOf(w)?.batchCount)})` })) : [];
  const current = summaryOf(active);

  const choose = (next: string) => {
    setWindow(next);
    setPage(0);
  };
  const changeSearch = (next: string) => {
    setSearch(next);
    setPage(0);
  };

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center" data-testid="expiry-filters">
        <SearchInput value={search} onChange={changeSearch} placeholder="Search medicine, code or batch" label="Search expiring stock" data-testid="expiry-search" />
        {options.length > 0 && <Segmented aria-label="Expiry window" value={active} onValueChange={choose} options={options} />}
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
      {active && (
        <p className="text-[12.5px] text-ink-3" data-testid="expiry-window-note">
          {windowNote(active)}
        </p>
      )}
    </div>
  );

  const figures = current
    ? [
        { label: "Batches", value: countText(current.batchCount) },
        { label: "Quantity", value: formatQty(current.qty) || "0" },
        { label: "Value", value: current.value ? formatMoney(current.value) : <span className="text-[15px] text-ink-3">No cost recorded</span>, hint: "At landed cost (rule to be confirmed)" },
      ]
    : undefined;

  const list = data?.items ?? [];
  const filtered = Boolean(q);
  const emptyTitle = filtered ? "No batches match." : active === EXPIRED_WINDOW ? "No expired stock. Nothing on the shelves is past its date." : `Nothing expires in the next ${active} days.`;
  const body = expiry.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void expiry.refetch()} data-testid="expiry-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(expiry.error, "Couldn't load the expiring stock.")}
    </Callout>
  ) : (
    <DataList items={list} getKey={(b) => b.batchId ?? ""} columns={COLUMNS} stacked={stacked} loading={expiry.isPending} emptyTitle={emptyTitle} data-testid="expiry-list" />
  );

  return (
    <ReportPage
      {...header}
      actions={<ExportButton permission={EXPIRY_PERMISSION} request={{ path: "/api/v1/stock/expiry", query: { window: active || undefined, q }, fallbackName: "stock-expiry.csv" }} data-testid="expiry-export" />}
      filters={filters}
      figures={figures}
      footer={
        <div className="flex flex-col gap-4">
          <Pagination page={page} size={EXPIRY_PAGE_SIZE} totalItems={data?.totalItems ?? 0} totalPages={data?.totalPages ?? 0} onPageChange={setPage} busy={expiry.isFetching} noun="batches" />
          {data && <ActionsCard actions={data.actions ?? []} />}
        </div>
      }
    >
      <div data-testid="expiry-overview">{body}</div>
    </ReportPage>
  );
}

/** What can be done with expiring stock: each action opens the page that does it. */
function ActionsCard({ actions }: { actions: readonly ExpiryAction[] }) {
  const router = useRouter();
  if (actions.length === 0) return null;
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="expiry-actions">
      <div>
        <h2 className="font-display text-[15px] font-semibold text-ink">Actions on expiring stock</h2>
        <p className="text-[12.5px] text-ink-3">Each one opens its own page. Nothing here changes your stock.</p>
      </div>
      <ul className="flex flex-col divide-y divide-line">
        {actions.map((a) => (
          <li key={a.key} className="flex flex-col gap-1.5 py-2.5 first:pt-0 last:pb-0 sm:flex-row sm:items-center sm:gap-3" data-testid={`expiry-action-${a.key}`}>
            <Button variant="outline" size="sm" disabled={!a.available || !actionHref(a.key)} className="sm:w-48 sm:justify-start" onClick={() => router.push(actionHref(a.key)!)}>
              {actionLabel(a.key)}
            </Button>
            <span className="flex min-w-0 flex-wrap items-center gap-2 text-[12.5px] text-ink-3">
              {a.reason}
            </span>
          </li>
        ))}
      </ul>
    </Card>
  );
}

function ExpiryCell({ batch }: { batch: ExpiryBatch }) {
  const tone = expiryRowTone(batch.daysToExpiry);
  return (
    <span className="flex flex-wrap items-center gap-2">
      <span className="tabular-nums text-ink-2">{batch.expiryDate ? formatDate(batch.expiryDate) : "No expiry"}</span>
      {tone && <Badge tint={tone.tint}>{tone.label}</Badge>}
    </span>
  );
}

function MedicineCell({ batch }: { batch: ExpiryBatch }) {
  return (
    <>
      <Link href={stockSearchHref(batch.itemCode)} className="block truncate text-[13.5px] font-medium text-ink underline-offset-2 hover:underline" data-testid="expiry-item-link">
        {batch.itemName}
      </Link>
      <span className="block font-mono text-[12px] text-ink-3">{batch.itemCode}</span>
    </>
  );
}

const COLUMNS: DataColumn<ExpiryBatch>[] = [
  { id: "item", header: "Medicine", track: "minmax(0,2fr)", cell: (b) => <MedicineCell batch={b} /> },
  { id: "batch", header: "Batch", track: "110px", className: "font-mono text-[13px]", cell: (b) => b.batchNo },
  { id: "expiry", header: "Expiry", track: "minmax(0,1.6fr)", cell: (b) => <ExpiryCell batch={b} /> },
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
      <ExpiryCell batch={b} />
    </>
  );
}
