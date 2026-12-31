"use client";

import { useState } from "react";
import type { OfferUsage } from "@marunthagam/api-client";
import { Button, Callout, DataList, DatePicker, Field, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useOfferUsage } from "../queries";

/** What each offer gave between two days, at the branches the person works at. Starts at this month. */
export function OfferUsageCard() {
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const usage = useOfferUsage(from, to);
  const first = from || usage.data?.from;
  const last = to || usage.data?.to;
  return (
    <section className="flex flex-col gap-4" data-testid="offer-usage">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
        <Field label="From">
          <DatePicker value={first} onChange={setFrom} max={last} placeholder="Pick a date" />
        </Field>
        <Field label="To">
          <DatePicker value={last} onChange={setTo} min={first} placeholder="Pick a date" />
        </Field>
        <p className="text-[13.5px] text-ink-2 sm:ml-auto sm:pb-2">
          Given in all <span className="font-semibold tabular-nums text-ink" data-testid="offer-usage-total">{usage.data ? formatMoney(usage.data.totalDiscount) : "—"}</span>
        </p>
      </div>
      {usage.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void usage.refetch()}>Try again</Button>}>
          {problemMessage(usage.error, "Couldn't load what the offers gave.")}
        </Callout>
      ) : (
        <DataList items={usage.data?.items ?? []} getKey={(u) => u.offerId ?? ""} columns={COLUMNS} stacked={stacked} loading={usage.isPending} emptyTitle="No offer was used between these days." />
      )}
      <p className="text-[12.5px] text-ink-3">Cancelled bills are left out. A return doesn&rsquo;t give a use back.</p>
    </section>
  );
}

const COLUMNS: DataColumn<OfferUsage>[] = [
  {
    id: "name",
    header: "Offer",
    track: "minmax(0,2fr)",
    cell: (u) => (
      <>
        <span className="block truncate text-[13.5px] font-medium text-ink">{u.name}</span>
        {u.couponCode && <span className="block font-mono text-[12px] text-ink-3">{u.couponCode}</span>}
      </>
    ),
  },
  { id: "bills", header: "Bills", track: "90px", className: "text-right", cell: (u) => <span className="tabular-nums">{u.bills}</span> },
  { id: "customers", header: "Customers", track: "100px", className: "text-right", cell: (u) => <span className="tabular-nums">{u.customers}</span> },
  { id: "discount", header: "Given", track: "130px", className: "text-right", cell: (u) => <span className="tabular-nums">{formatMoney(u.discount)}</span> },
  { id: "total", header: "Bill value", track: "140px", className: "text-right", cell: (u) => <span className="tabular-nums">{formatMoney(u.billTotal)}</span> },
  { id: "last", header: "Last used", track: "120px", cell: (u) => <span className="tabular-nums text-ink-2">{u.lastUsed ? formatDate(u.lastUsed) : ""}</span> },
];

function stacked(u: OfferUsage) {
  return (
    <>
      <span className="flex items-center justify-between gap-2 text-[13.5px]">
        <span className="min-w-0 truncate font-medium text-ink">{u.name}</span>
        <span className="tabular-nums text-ink">{formatMoney(u.discount)}</span>
      </span>
      <span className="text-[12px] tabular-nums text-ink-3">
        {u.bills} {u.bills === 1 ? "bill" : "bills"} worth {formatMoney(u.billTotal)}
      </span>
    </>
  );
}
