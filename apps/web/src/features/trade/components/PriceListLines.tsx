"use client";

import { useState } from "react";
import type { SupplierOfferList } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataTable, Pagination, Segmented, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { OFFER_PAGE_SIZE, useOfferLines } from "../marketplaceQueries";
import { MatchOfferDialog, type OfferRef } from "./MatchOfferDialog";

/** The lines of one price list; the ones that are not a medicine of ours yet come first. */
export function PriceListLines({ list, onClose }: { list: SupplierOfferList; onClose: () => void }) {
  const [view, setView] = useState(list.unmatched ? "unmatched" : "all");
  const [page, setPage] = useState(0);
  const [matching, setMatching] = useState<OfferRef | null>(null);
  const lines = useOfferLines(list.supplierId ?? "", view === "unmatched", page);
  return (
    <section className="flex flex-col gap-3" aria-label={`Price list of ${list.supplierName}`} data-testid="list-lines">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-[15px] font-medium text-ink">{list.supplierName}</h2>
        <div className="flex flex-wrap items-center gap-2">
          <Segmented
            aria-label="Show"
            value={view}
            onValueChange={(v) => {
              setView(v);
              setPage(0);
            }}
            options={[
              { value: "unmatched", label: "To match" },
              { value: "all", label: "All" },
            ]}
          />
          <Button size="sm" variant="outline" onClick={onClose}>
            Close
          </Button>
        </div>
      </div>
      {lines.isError ? (
        <Callout tone="critical">{problemMessage(lines.error, "Couldn't load the lines.")}</Callout>
      ) : (
        <>
          <DataTable
            label={`Lines of ${list.supplierName}`}
            rows={lines.data?.items ?? []}
            getKey={(l) => l.id ?? ""}
            loading={lines.isPending}
            emptyTitle={view === "unmatched" ? "Every line is matched to a medicine." : "No lines."}
            columns={[
              {
                key: "name",
                header: "On their list",
                cell: (l) => (
                  <span className="block py-1.5">
                    <span className="font-medium">{l.name}</span>
                    <span className="block text-[12px] text-ink-3">{[l.code, l.packLabel, l.manufacturer].filter(Boolean).join(" · ")}</span>
                  </span>
                ),
              },
              { key: "ours", header: "Your medicine", cell: (l) => l.itemName ?? <Badge tint="amber">Not matched</Badge> },
              { key: "rate", header: "Rate", numeric: true, cell: (l) => (l.rate ? formatMoney(l.rate) : "") },
              { key: "disc", header: "Disc %", numeric: true, cell: (l) => l.discountPct },
              { key: "scheme", header: "Scheme", cell: (l) => (l.schemeBuy ? `${l.schemeBuy} + ${l.schemeFree}` : "") },
              { key: "stock", header: "Stock", numeric: true, cell: (l) => l.stockQty ?? "" },
              {
                key: "do",
                header: <span className="sr-only">Match</span>,
                cell: (l) => (
                  <Button size="sm" variant="ghost" aria-label={`Match ${l.name}`} onClick={() => setMatching({ id: l.id ?? "", name: l.name ?? "", detail: [l.packLabel, l.manufacturer].filter(Boolean).join(" · ") })} data-testid="list-match">
                    {l.itemId ? "Change" : "Match"}
                  </Button>
                ),
              },
            ]}
          />
          {(lines.data?.totalPages ?? 0) > 1 && <Pagination page={page} size={OFFER_PAGE_SIZE} totalItems={lines.data?.totalItems ?? 0} totalPages={lines.data?.totalPages ?? 0} onPageChange={setPage} busy={lines.isFetching} noun="lines" />}
        </>
      )}
      <MatchOfferDialog offer={matching} onClose={() => setMatching(null)} />
    </section>
  );
}
