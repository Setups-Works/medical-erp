"use client";

import type { MarketplaceItem, MarketplaceOffer } from "@marunthagam/api-client";
import { Badge, Button, Card, Table, TBody, Td, Th, THead, Tr, formatMoney } from "@marunthagam/ui";
import { offerKeys, offerSource, offerStock } from "../marketplaceUtils";

type Props = { item: MarketplaceItem; inBasket: boolean; onAdd: (item: MarketplaceItem, choice: string | null) => void; onMatch: (offer: MarketplaceOffer) => void };

/** One medicine and every distributor that offers it, cheapest first. */
export function MarketplaceOffers({ item, inBasket, onAdd, onMatch }: Props) {
  const offers = item.offers ?? [];
  const orderable = offerKeys(item).length > 0;
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="market-item">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 className="text-[14px] font-medium text-ink">{item.name}</h2>
          <p className="text-[12.5px] text-ink-3">{item.itemId ? item.packLabel : "Not matched to one of your medicines yet"}</p>
        </div>
        {item.itemId && orderable && (
          <Button size="sm" onClick={() => onAdd(item, null)} aria-label={`Add ${item.name} at the best price`} data-testid="market-add">
            {inBasket ? "Use the best price" : "Add at the best price"}
          </Button>
        )}
      </div>
      <Table aria-label={`Offers for ${item.name}`}>
        <THead>
          <tr>
            <Th>Distributor</Th>
            <Th numeric>Rate</Th>
            <Th numeric>Disc %</Th>
            <Th numeric>Net rate</Th>
            <Th>Scheme</Th>
            <Th>Stock</Th>
            <Th>
              <span className="sr-only">Action</span>
            </Th>
          </tr>
        </THead>
        <TBody>
          {offers.map((o) => {
            const source = offerSource(o);
            return (
              <Tr key={o.key} data-testid="market-offer">
                <Td className="py-1.5">
                  <span className="flex flex-wrap items-center gap-2">
                    <span className="font-medium">{o.distributorName}</span>
                    <Badge tint={source.tint}>{source.label}</Badge>
                    {o.best && <Badge tint="green">Lowest</Badge>}
                  </span>
                  <span className="block text-[12px] text-ink-3">{[o.name !== item.name && o.name, o.packLabel, o.contractRate && o.source === "LIST" && "your agreed rate"].filter(Boolean).join(" · ")}</span>
                </Td>
                <Td numeric>{o.rate ? formatMoney(o.rate) : "No rate"}</Td>
                <Td numeric>{o.discountPct}</Td>
                <Td numeric>{o.netRate ? formatMoney(o.netRate) : ""}</Td>
                <Td className="whitespace-nowrap">{o.freeScheme ?? ""}</Td>
                <Td className="whitespace-nowrap">{offerStock(o)}</Td>
                <Td className="text-right">
                  {o.problem === "NOT_MATCHED" ? (
                    <Button size="sm" variant="outline" onClick={() => onMatch(o)} aria-label={`Match ${o.name} of ${o.distributorName}`} data-testid="market-match">
                      Match
                    </Button>
                  ) : o.problem ? null : (
                    <Button size="sm" variant="ghost" onClick={() => onAdd(item, o.key ?? null)} aria-label={`Order ${item.name} from ${o.distributorName}`} data-testid="market-choose">
                      Choose
                    </Button>
                  )}
                </Td>
              </Tr>
            );
          })}
        </TBody>
      </Table>
    </Card>
  );
}
