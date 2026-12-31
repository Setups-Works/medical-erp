"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { Offer } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, DataList, Pagination, ReportPage, SearchInput, Segmented, Tabs, TabsContent, TabsList, TabsTrigger, formatMoney, isoDateInZone, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { OFFER_PAGE_SIZE, useOfferOptions, useOffers } from "../queries";
import { ALL, OFFER_MANAGE, OFFER_VIEW, STATE_OPTIONS, kindLabel, stateBadge, whenText } from "../utils";
import { OfferDialog } from "./OfferDialog";
import { OfferUsageCard } from "./OfferUsageCard";

/** The pharmacy's calendar day, for a new offer's first day (the API judges the days with the same zone). */
const BUSINESS_ZONE = "Asia/Kolkata";

/**
 * Offers and coupons (/crm/offers, CRM-05, PRC-15): what the counter takes off by itself or for a coupon code, and what
 * the offers gave. With pricing.offer.manage a row opens the change dialog; someone who doesn't work at every branch can
 * change only their own branches' offers. Offers are switched off, never deleted.
 */
export function OffersScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [state, setState] = useState(ALL);
  const [coupon, setCoupon] = useState(false);
  const [page, setPage] = useState(0);
  const [dialog, setDialog] = useState<{ offer: Offer | null } | null>(null);
  const ready = !permissions.isPending && !permissions.isError;
  const canManage = ready && permissions.has(OFFER_MANAGE);
  const offers = useOffers({ q, state, coupon: coupon || undefined }, page);
  const options = useOfferOptions(ready && permissions.has(OFFER_VIEW));
  const header = { eyebrow: "CRM", title: "Offers and coupons", description: "Discounts the counter gives by itself, or for a coupon code." };

  if (ready && !permissions.has(OFFER_VIEW)) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see offers. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const filtered = Boolean(q) || state !== ALL || coupon;

  return (
    <>
      <ReportPage
        {...header}
        actions={
          canManage && (
            <Button onClick={() => setDialog({ offer: null })} disabled={!options.data} data-testid="offer-add">
              Add offer
            </Button>
          )
        }
      >
        <Tabs defaultValue="offers">
          <TabsList>
            <TabsTrigger value="offers">Offers</TabsTrigger>
            <TabsTrigger value="usage">What they gave</TabsTrigger>
          </TabsList>
          <TabsContent value="offers" className="flex flex-col gap-4 pt-4">
            <div className="flex flex-col gap-3 lg:flex-row lg:items-center">
              <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search name or code" label="Search offers" data-testid="offer-search" />
              <Segmented aria-label="State" value={state} onValueChange={reset(setState)} options={STATE_OPTIONS} />
              <label className="flex items-center gap-2 text-[13.5px] text-ink">
                <Checkbox checked={coupon} onChange={(e) => reset(setCoupon)(e.target.checked)} data-testid="offer-coupon-only" />
                With a code
              </label>
            </div>
            {offers.isError ? (
              <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void offers.refetch()}>Try again</Button>}>
                {problemMessage(offers.error, "Couldn't load the offers.")}
              </Callout>
            ) : (
              <DataList
                items={offers.data?.items ?? []}
                getKey={(o) => o.id ?? ""}
                columns={COLUMNS}
                stacked={stacked}
                onSelect={canManage && options.data ? (offer) => (offer.canEdit ? setDialog({ offer }) : toast.info("This offer is for branches you don't work at, so you can't change it.")) : undefined}
                loading={offers.isPending}
                emptyTitle={filtered ? "No offer matches. Try another search or state." : "No offers yet. Add one and the counter gives it from its first day."}
              />
            )}
            <Pagination page={page} size={OFFER_PAGE_SIZE} totalItems={offers.data?.totalItems ?? 0} totalPages={offers.data?.totalPages ?? 0} onPageChange={setPage} busy={offers.isFetching} noun="offers" />
            <p className="text-[12.5px] text-ink-3" data-testid="offer-note">
              {options.data?.prescriptionItems ? "Prescription medicines get offers too, because the business setting is on." : "Prescription medicines get no offers unless the business setting is turned on."} Some state pharmacy councils act against shops that advertise medicine discounts, so check yours before putting an offer on a board.
            </p>
          </TabsContent>
          <TabsContent value="usage" className="pt-4">
            <OfferUsageCard />
          </TabsContent>
        </Tabs>
      </ReportPage>
      {dialog && options.data && <OfferDialog offer={dialog.offer} options={options.data} today={isoDateInZone(BUSINESS_ZONE)} onClose={() => setDialog(null)} />}
    </>
  );
}

function StateBadge({ offer }: { offer: Offer }) {
  const badge = stateBadge(offer.state);
  return <Badge tint={badge.tint}>{badge.label}</Badge>;
}

const who = (o: Offer) => [o.branchName ?? "All branches", o.segmentName].filter(Boolean).join(" · ");
const used = (o: Offer) => (o.uses ? `${o.uses}${o.maxUses ? ` of ${o.maxUses}` : ""} · ${formatMoney(o.discountGiven)}` : o.maxUses ? `0 of ${o.maxUses}` : "Not yet");

const COLUMNS: DataColumn<Offer>[] = [
  {
    id: "name",
    header: "Offer",
    track: "minmax(0,1.5fr)",
    cell: (o) => (
      <>
        <span className="block truncate text-[13.5px] font-medium text-ink">{o.name}</span>
        <span className="block truncate text-[12px] text-ink-3">{o.couponCode ? <span className="font-mono">{o.couponCode}</span> : kindLabel(o.kind)}</span>
      </>
    ),
  },
  { id: "summary", header: "Gives", track: "minmax(0,1.8fr)", cell: (o) => <span className="text-ink">{o.summary}</span> },
  {
    id: "when",
    header: "When and where",
    track: "minmax(0,1.6fr)",
    cell: (o) => (
      <>
        <span className="block truncate tabular-nums text-ink-2">{whenText(o)}</span>
        <span className="block truncate text-[12px] text-ink-3">{who(o)}</span>
      </>
    ),
  },
  { id: "used", header: "Used", track: "minmax(0,1fr)", cell: (o) => <span className="tabular-nums text-ink-2">{used(o)}</span> },
  { id: "state", header: "State", track: "96px", cell: (o) => <StateBadge offer={o} /> },
];

function stacked(o: Offer) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{o.name}</span>
        <StateBadge offer={o} />
      </span>
      <span className="text-[12.5px] text-ink-2">{o.summary}</span>
      <span className="flex flex-wrap gap-x-3 gap-y-1 text-[12px] tabular-nums text-ink-3">
        {o.couponCode && <span className="font-mono">{o.couponCode}</span>}
        <span>{whenText(o)}</span>
        <span>{who(o)}</span>
        <span>{used(o)}</span>
      </span>
    </>
  );
}
