"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { Offer } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Pagination, SearchInput, Segmented, formatMoney, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { OFFER_PAGE_SIZE, useOfferOptions, useOffers } from "@/features/offers/queries";
import { ALL, OFFER_MANAGE, STATE_OPTIONS, stateBadge } from "@/features/offers/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { flashWhen } from "../utils";
import { FlashSaleDialog } from "./FlashSaleDialog";

/** Prices for a short time. They are offers of their own kind, so the counter applies them by itself. */
export function FlashSales() {
  const permissions = usePermissions();
  const canManage = permissions.has(OFFER_MANAGE);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [state, setState] = useState(ALL);
  const [page, setPage] = useState(0);
  const [dialog, setDialog] = useState<{ sale: Offer | null } | null>(null);
  const sales = useOffers({ q, state, flash: true }, page);
  const options = useOfferOptions(true);
  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-col gap-3 lg:flex-row lg:items-center">
        <SearchInput value={search} onChange={(v) => { setSearch(v); setPage(0); }} placeholder="Search name" label="Search flash sales" data-testid="flash-search" />
        <Segmented aria-label="State" value={state} onValueChange={(v) => { setState(v); setPage(0); }} options={STATE_OPTIONS} />
        {canManage && <Button className="lg:ml-auto" onClick={() => setDialog({ sale: null })} disabled={!options.data} data-testid="flash-add">Add flash sale</Button>}
      </div>
      {sales.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void sales.refetch()}>Try again</Button>}>
          {problemMessage(sales.error, "Couldn't load the flash sales.")}
        </Callout>
      ) : (
        <DataList
          items={sales.data?.items ?? []}
          getKey={(o) => o.id ?? ""}
          columns={COLUMNS}
          stacked={stacked}
          onSelect={canManage && options.data ? (sale) => (sale.canEdit ? setDialog({ sale }) : toast.info("This sale is for branches you don't work at, so you can't change it.")) : undefined}
          loading={sales.isPending}
          emptyTitle={q || state !== ALL ? "No flash sale matches. Try another search or state." : "No flash sales yet. Add one and the counter uses its prices from the time it starts."}
        />
      )}
      <Pagination page={page} size={OFFER_PAGE_SIZE} totalItems={sales.data?.totalItems ?? 0} totalPages={sales.data?.totalPages ?? 0} onPageChange={setPage} busy={sales.isFetching} noun="flash sales" />
      {options.data && !options.data.prescriptionItems && <p className="text-[12.5px] text-ink-3">Prescription medicines keep their normal price unless the business setting for offers on them is turned on.</p>}
      {dialog && options.data && <FlashSaleDialog sale={dialog.sale} options={options.data} onClose={() => setDialog(null)} />}
    </div>
  );
}

function StateBadge({ sale }: { sale: Offer }) {
  const badge = stateBadge(sale.state);
  return <Badge tint={badge.tint}>{badge.label}</Badge>;
}

const used = (o: Offer) => (o.uses ? `${o.uses} ${o.uses === 1 ? "bill" : "bills"} · ${formatMoney(o.discountGiven)}` : "Not yet");

const COLUMNS: DataColumn<Offer>[] = [
  {
    id: "name",
    header: "Flash sale",
    track: "minmax(0,1.4fr)",
    cell: (o) => (
      <>
        <span className="block truncate text-[13.5px] font-medium text-ink">{o.name}</span>
        <span className="block truncate text-[12px] text-ink-3">{o.branchName ?? "All branches"}</span>
      </>
    ),
  },
  { id: "prices", header: "Prices", track: "minmax(0,1.6fr)", cell: (o) => <span className="text-ink">{o.summary}</span> },
  { id: "when", header: "When", track: "minmax(0,1.8fr)", cell: (o) => <span className="tabular-nums text-ink-2">{flashWhen(o)}</span> },
  { id: "used", header: "Used", track: "minmax(0,1fr)", cell: (o) => <span className="tabular-nums text-ink-2">{used(o)}</span> },
  { id: "state", header: "State", track: "96px", cell: (o) => <StateBadge sale={o} /> },
];

function stacked(o: Offer) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{o.name}</span>
        <StateBadge sale={o} />
      </span>
      <span className="text-[12.5px] text-ink-2">{o.summary}</span>
      <span className="flex flex-wrap gap-x-3 gap-y-1 text-[12px] tabular-nums text-ink-3">
        <span>{flashWhen(o)}</span>
        <span>{o.branchName ?? "All branches"}</span>
        <span>{used(o)}</span>
      </span>
    </>
  );
}
