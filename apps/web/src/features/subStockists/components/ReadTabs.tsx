"use client";

import Link from "next/link";
import { useState } from "react";
import type { SubStockistClaim, SubStockistHolding, SubStockistSupply } from "@marunthagam/api-client";
import { Badge, DataList, Pagination, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { SUB_PAGE_SIZE, useSubClaims, useSubStock, useSubSupplies } from "../queries";
import { LoadError } from "./LoadError";

const name = (text?: string) => <span className="block truncate text-[13.5px] font-medium text-ink">{text}</span>;
const number = (text?: string) => <span className="tabular-nums text-ink-2">{text}</span>;

const STOCK: DataColumn<SubStockistHolding>[] = [
  { id: "item", header: "Medicine", track: "minmax(0,2fr)", cell: (h) => name(h.itemName) },
  { id: "supplied", header: "Sent", track: "minmax(0,0.7fr)", cell: (h) => number(h.supplied) },
  { id: "returned", header: "Returned", track: "minmax(0,0.7fr)", cell: (h) => number(h.returned) },
  { id: "sold", header: "Sold", track: "minmax(0,0.7fr)", cell: (h) => number(h.sold) },
  { id: "held", header: "Held", track: "minmax(0,0.7fr)", cell: (h) => <span className="tabular-nums font-medium text-ink">{h.held}</span> },
];

export function StockTab({ id }: { id: string }) {
  const stock = useSubStock(id);
  if (stock.isError) return <LoadError error={stock.error} what="the stock" onRetry={() => void stock.refetch()} />;
  return (
    <DataList
      items={stock.data ?? []}
      getKey={(h) => h.itemId ?? ""}
      columns={STOCK}
      stacked={(h) => (
        <>
          {name(h.itemName)}
          <span className="text-[12px] tabular-nums text-ink-3">
            Sent {h.supplied} · Returned {h.returned} · Sold {h.sold} · Held {h.held}
          </span>
        </>
      )}
      loading={stock.isPending}
      emptyTitle="Nothing sent to them since the start date."
      data-testid="substockist-stock"
    />
  );
}

const SUPPLIES: DataColumn<SubStockistSupply>[] = [
  { id: "bill", header: "Bill", track: "minmax(0,1.4fr)", cell: (s) => <Link className="font-mono text-[13px] text-ink underline" href={`/sales/invoices/detail/?id=${encodeURIComponent(s.invoiceId ?? "")}`}>{s.docNo}</Link> },
  { id: "date", header: "Date", track: "minmax(0,1fr)", cell: (s) => number(formatDate(s.docDate)) },
  { id: "taxable", header: "Before GST", track: "minmax(0,1fr)", cell: (s) => number(formatMoney(s.taxable)) },
  { id: "total", header: "Total", track: "minmax(0,1fr)", cell: (s) => number(formatMoney(s.total)) },
];

export function SuppliesTab({ id }: { id: string }) {
  const [page, setPage] = useState(0);
  const supplies = useSubSupplies(id, page);
  if (supplies.isError) return <LoadError error={supplies.error} what="the bills" onRetry={() => void supplies.refetch()} />;
  return (
    <div className="flex flex-col gap-3">
      <DataList
        items={supplies.data?.items ?? []}
        getKey={(s) => s.invoiceId ?? ""}
        columns={SUPPLIES}
        stacked={(s) => (
          <>
            <span className="font-mono text-[13px] text-ink">{s.docNo}</span>
            <span className="text-[12px] tabular-nums text-ink-3">
              {formatDate(s.docDate)} · {formatMoney(s.total)}
            </span>
          </>
        )}
        loading={supplies.isPending}
        emptyTitle="No wholesale bill since the start date."
        data-testid="substockist-supplies"
      />
      <Pagination page={page} size={SUB_PAGE_SIZE} totalItems={supplies.data?.totalItems ?? 0} totalPages={supplies.data?.totalPages ?? 0} onPageChange={setPage} busy={supplies.isFetching} noun="bills" />
    </div>
  );
}

const CLAIMS: DataColumn<SubStockistClaim>[] = [
  { id: "no", header: "Claim", track: "minmax(0,1.2fr)", cell: (c) => <span className="font-mono text-[13px] text-ink">{c.docNo}</span> },
  { id: "date", header: "Date", track: "minmax(0,1fr)", cell: (c) => number(formatDate(c.docDate)) },
  { id: "claimed", header: "Claimed", track: "minmax(0,1fr)", cell: (c) => number(formatMoney(c.claimed)) },
  { id: "credited", header: "Credited", track: "minmax(0,1fr)", cell: (c) => number(c.credited == null ? "—" : formatMoney(c.credited)) },
  { id: "status", header: "Status", track: "110px", cell: (c) => <Badge tint={c.status === "RESOLVED" ? "green" : "slate"}>{c.status}</Badge> },
];

export function ClaimsTab({ id }: { id: string }) {
  const claims = useSubClaims(id);
  if (claims.isError) return <LoadError error={claims.error} what="the claims" onRetry={() => void claims.refetch()} />;
  return (
    <div className="flex flex-col gap-3">
      <p className="text-[12.5px] text-ink-3">
        Claims are recorded and answered on <Link className="underline" href="/wholesale/claims/">Customer claims</Link>.
      </p>
      <DataList
        items={claims.data ?? []}
        getKey={(c) => c.id ?? ""}
        columns={CLAIMS}
        stacked={(c) => (
          <>
            <span className="font-mono text-[13px] text-ink">{c.docNo}</span>
            <span className="text-[12px] tabular-nums text-ink-3">
              {formatDate(c.docDate)} · {formatMoney(c.claimed)} · {c.status}
            </span>
          </>
        )}
        loading={claims.isPending}
        emptyTitle="No claim since the start date."
        data-testid="substockist-claims"
      />
    </div>
  );
}
