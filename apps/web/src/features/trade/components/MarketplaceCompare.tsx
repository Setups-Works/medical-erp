"use client";

import { useMemo, useRef, useState } from "react";
import Link from "next/link";
import type { MarketplaceItem, MarketplaceOffer, MarketplaceOrder, TradeCatalogueItem } from "@marunthagam/api-client";
import { Button, Callout, EmptyState, SearchInput, Skeleton } from "@marunthagam/ui";
import { isTradeQty } from "@marunthagam/validation";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { problemMessage } from "@/lib/problem";
import { useMarketplaceCompare, useMarketplaceItems } from "../marketplaceQueries";
import { offerKeys, type BasketLine } from "../marketplaceUtils";
import { MarketplaceBasket } from "./MarketplaceBasket";
import { MarketplaceOffers } from "./MarketplaceOffers";
import { MatchItemDialog } from "./MatchItemDialog";
import { MatchOfferDialog } from "./MatchOfferDialog";
import { PlacedOrders } from "./PlacedOrders";

/** Search, compare and fill the basket. The basket is priced again by the API on every change; only that price can be ordered. */
export function MarketplaceCompare() {
  const [text, setText] = useState("");
  const [lines, setLines] = useState<BasketLine[]>([]);
  const [placed, setPlaced] = useState<MarketplaceOrder[]>([]);
  const [matching, setMatching] = useState<MarketplaceOffer | null>(null);
  // Any change to the basket makes a new request; the same basket retried keeps its key, so nothing is ordered twice.
  const requestKey = useIdempotencyKey();
  const search = useRef<HTMLInputElement>(null);
  const q = searchTerm(useDebouncedValue(text));
  const found = useMarketplaceItems(q);

  const asked = useMemo(() => lines.filter((l) => isTradeQty(l.qty)).map((l) => ({ itemId: l.item.itemId ?? "", qty: l.qty.trim(), offerKeys: offerKeys(l.item) })), [lines]);
  const settled = useDebouncedValue(asked);
  const compare = useMarketplaceCompare(settled);
  const current = settled === asked && asked.length === lines.length && !compare.isFetching && !compare.isError && !compare.isPlaceholderData;

  const add = (item: MarketplaceItem, choice: string | null) => {
    requestKey.reset();
    setPlaced([]);
    setLines((all) => (all.some((l) => l.item.itemId === item.itemId) ? all.map((l) => (l.item.itemId === item.itemId ? { ...l, item, choice } : l)) : [...all, { item, qty: "1", choice }]));
    requestAnimationFrame(() => document.querySelector<HTMLInputElement>(`[data-basket="${item.itemId}"]`)?.select());
  };

  const menoMatch: TradeCatalogueItem | null =
    matching?.source === "MENO" ? { distributorItemId: matching.distributorItemId, code: matching.code, name: matching.name, packLabel: matching.packLabel, manufacturer: matching.manufacturer } : null;
  const results = found.data?.items ?? [];

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-col gap-1.5">
        <SearchInput ref={search} value={text} onChange={setText} label="Search every distributor" placeholder="Search by name, code or barcode" data-testid="market-search" />
        {text.trim().length > 0 && text.trim().length < MIN_SEARCH && <p className="text-[12.5px] text-ink-3">{`Type at least ${MIN_SEARCH} letters to search.`}</p>}
      </div>
      {found.isError && (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void found.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(found.error, "Couldn't ask the distributors.")}
        </Callout>
      )}
      {q && (found.data?.unavailable ?? []).length > 0 && <Callout tone="warning">{`No answer just now from ${found.data?.unavailable?.join(", ")}. Their offers are missing here.`}</Callout>}
      {q && found.isPending && <Skeleton className="h-40" />}
      {q && found.data && results.length === 0 && <EmptyState title="Nobody offers a medicine by that name. Link a distributor on Marunthagam, or load a distributor's price list." />}
      {q && results.map((i) => <MarketplaceOffers key={i.itemId ?? i.offers?.[0]?.key} item={i} inBasket={lines.some((l) => i.itemId && l.item.itemId === i.itemId)} onAdd={add} onMatch={setMatching} />)}
      {!q && lines.length === 0 && placed.length === 0 && (
        <EmptyState
          title={
            <>
              Search for a medicine to compare distributors. Those on Marunthagam answer live.{" "}
              <Link href="/wholesale/distributor-orders/" className="font-medium text-ink underline">
                Link one with its code
              </Link>
              . For the others, load the price list they send you.
            </>
          }
        />
      )}
      {placed.length > 0 && <PlacedOrders orders={placed} />}
      {lines.length > 0 && (
        <MarketplaceBasket
          lines={lines}
          requestKey={requestKey}
          priced={compare.data?.items ?? []}
          unavailable={compare.data?.unavailable ?? []}
          current={current}
          error={compare.isError ? compare.error : null}
          onRetry={() => void compare.refetch()}
          onChange={setLines}
          onDone={() => search.current?.focus()}
          onPlaced={(orders) => {
            // What failed stays in the basket under the same request key; the rest is ordered.
            const failed = new Set(orders.filter((o) => o.status === "FAILED").flatMap((o) => o.itemIds ?? []));
            setPlaced(orders);
            setLines((all) => all.filter((l) => failed.has(l.item.itemId ?? "")));
          }}
        />
      )}
      <MatchItemDialog connectionId={matching?.connectionId ?? ""} item={menoMatch} onClose={() => setMatching(null)} onMatched={() => setMatching(null)} />
      <MatchOfferDialog offer={matching?.offerId ? { id: matching.offerId, name: matching.name ?? "", detail: [matching.packLabel, matching.manufacturer, matching.distributorName].filter(Boolean).join(" · ") } : null} onClose={() => setMatching(null)} />
    </div>
  );
}
