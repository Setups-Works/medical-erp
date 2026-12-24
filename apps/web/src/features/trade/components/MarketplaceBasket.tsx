"use client";

import { useState } from "react";
import type { MarketplaceItem, MarketplaceOrder } from "@marunthagam/api-client";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, Card, DatePicker, Field, Input, Select, Table, TBody, Td, Th, THead, Tr, formatMoney } from "@marunthagam/ui";
import { TRADE_ORDER_NOTES_MAX, TRADE_QTY_MESSAGE, isTradeQty, marketplaceOrderForm } from "@marunthagam/validation";
import { useOrderOptions } from "@/features/purchase/queries";
import type { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { problemMessage } from "@/lib/problem";
import { usePlaceMarketplaceOrders } from "../marketplaceQueries";
import { chosenOffer, grandTotal, offerStock, totalsBySupplier, type BasketLine } from "../marketplaceUtils";

const BEST = "best";
type Props = {
  lines: BasketLine[];
  requestKey: ReturnType<typeof useIdempotencyKey>;
  priced: MarketplaceItem[];
  unavailable: string[];
  /** The prices shown are for exactly this basket. */
  current: boolean;
  error: unknown;
  onRetry: () => void;
  onChange: (next: (lines: BasketLine[]) => BasketLine[]) => void;
  onDone: () => void;
  onPlaced: (orders: MarketplaceOrder[]) => void;
};

/** The basket: a quantity and a distributor for each medicine, the total for each distributor, and one button to order all. */
export function MarketplaceBasket({ lines, requestKey: key, priced, unavailable, current, error, onRetry, onChange, onDone, onPlaced }: Props) {
  const options = useOrderOptions();
  const branches = options.data?.branches ?? [];
  const [branchId, setBranchId] = useState("");
  const [expectedDate, setExpectedDate] = useState("");
  const [notes, setNotes] = useState("");
  const [problem, setProblem] = useState<string | null>(null);
  const place = usePlaceMarketplaceOrders();
  const branch = branchId || (branches.length === 1 ? (branches[0]?.id ?? "") : "");

  const byItem = new Map(priced.map((i) => [i.itemId, i]));
  const rows = lines.map((l) => ({ line: l, priced: byItem.get(l.item.itemId), offer: chosenOffer(l, byItem.get(l.item.itemId)) }));
  const totals = totalsBySupplier(rows.flatMap((r) => (r.offer ? [r.offer] : [])));
  const ready = current && rows.every((r) => r.offer);

  const edit = (change: () => void) => {
    key.reset();
    setProblem(null);
    change();
  };
  const update = (itemId: string | undefined, patch: Partial<BasketLine>) => edit(() => onChange((all) => all.map((l) => (l.item.itemId === itemId ? { ...l, ...patch } : l))));

  const order = async () => {
    setProblem(null);
    const checked = marketplaceOrderForm.safeParse({ branchId: branch, expectedDate, notes, lines: rows.map((r) => ({ itemId: r.line.item.itemId ?? "", qty: r.line.qty.trim(), offerKey: r.offer?.key ?? "" })) });
    if (!checked.success) return setProblem(checked.error.issues[0]?.message ?? "Check the basket.");
    if (!ready) return;
    try {
      const done = await place.mutateAsync({
        idempotencyKey: key.get(),
        body: {
          branchId: branch,
          expectedDate: expectedDate || undefined,
          notes: checked.data.notes || undefined,
          lines: rows.map((r) => ({ itemId: r.line.item.itemId ?? "", qty: r.line.qty.trim(), offerKey: r.offer?.key ?? "", amount: r.offer?.amount ?? "0", freeQty: r.offer?.freeQty ?? "0" })),
        },
      });
      const orders = done.orders ?? [];
      if (!orders.some((o) => o.status === "FAILED")) key.reset();
      onPlaced(orders);
    } catch (e) {
      setProblem(problemMessage(e, "Couldn't place the orders. Try again."));
      if (isApiError(e) && e.code === "TRADE_RATE_CHANGED") {
        key.reset();
        onRetry();
      }
    }
  };

  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      data-testid="market-basket"
      onSubmit={(e) => {
        e.preventDefault();
        void order();
      }}
    >
      <h2 className="text-[15px] font-medium text-ink">Your basket</h2>
      {problem && <Callout tone="critical">{problem}</Callout>}
      {options.isError && <Callout tone="critical">{problemMessage(options.error, "Couldn't load your branches.")}</Callout>}
      {Boolean(error) && (
        <Callout
          tone="critical"
          action={
            <Button type="button" variant="outline" size="sm" onClick={onRetry}>
              Try again
            </Button>
          }
        >
          {problemMessage(error, "Couldn't price the basket.")}
        </Callout>
      )}
      {unavailable.length > 0 && <Callout tone="warning">{`No answer just now from ${unavailable.join(", ")}. Try again, or choose another distributor.`}</Callout>}
      <Table aria-label="Basket" data-testid="market-lines">
        <THead>
          <tr>
            <Th>Medicine</Th>
            <Th numeric>Qty</Th>
            <Th>Order from</Th>
            <Th numeric>Free</Th>
            <Th numeric>Cost each</Th>
            <Th numeric>Amount</Th>
            <Th>
              <span className="sr-only">Remove</span>
            </Th>
          </tr>
        </THead>
        <TBody>
          {rows.map(({ line, priced: p, offer }) => {
            const badQty = !isTradeQty(line.qty);
            const usable = (p?.offers ?? line.item.offers ?? []).filter((o) => !o.problem);
            const gone = current && !offer;
            return (
              <Tr key={line.item.itemId}>
                <Td className="py-1.5">
                  <span className="font-medium">{line.item.name}</span>
                  <span className="block text-[12px] text-ink-3">{line.item.packLabel}</span>
                  {badQty && (
                    <span role="alert" className="block text-[12px] text-critical">
                      {TRADE_QTY_MESSAGE}
                    </span>
                  )}
                </Td>
                <Td numeric>
                  <Input
                    data-basket={line.item.itemId}
                    inputMode="decimal"
                    className="w-20 text-right"
                    aria-label={`Quantity of ${line.item.name}`}
                    aria-invalid={badQty}
                    value={line.qty}
                    onChange={(e) => update(line.item.itemId, { qty: e.target.value })}
                    onKeyDown={(e) => {
                      if (e.key !== "Enter") return;
                      e.preventDefault();
                      onDone();
                    }}
                    data-testid="market-qty"
                  />
                </Td>
                <Td className="min-w-56">
                  <Select
                    aria-label={`Distributor for ${line.item.name}`}
                    value={line.choice ?? BEST}
                    onValueChange={(v) => update(line.item.itemId, { choice: v === BEST ? null : v })}
                    options={[
                      { value: BEST, label: usable[0] ? `Best: ${usable[0].distributorName}` : "Best price" },
                      ...usable.map((o) => ({ value: o.key ?? "", label: [o.distributorName, o.unitCost && `${formatMoney(o.unitCost)} each`, o.shortOfStock && "short of stock"].filter(Boolean).join(" · ") })),
                    ]}
                  />
                  {offer?.shortOfStock && <span className="block text-[12px] text-ink-3">{`${offerStock(offer)}. They may send less.`}</span>}
                  {gone && (
                    <span role="alert" className="block text-[12px] text-critical">
                      This offer is gone. Choose another distributor or remove the medicine.
                    </span>
                  )}
                </Td>
                <Td numeric>{offer?.freeQty ?? ""}</Td>
                <Td numeric>{offer?.unitCost ? formatMoney(offer.unitCost) : ""}</Td>
                <Td numeric>{offer?.amount ? formatMoney(offer.amount) : ""}</Td>
                <Td>
                  <Button type="button" size="sm" variant="ghost" aria-label={`Remove ${line.item.name}`} onClick={() => edit(() => onChange((all) => all.filter((l) => l.item.itemId !== line.item.itemId)))}>
                    Remove
                  </Button>
                </Td>
              </Tr>
            );
          })}
        </TBody>
      </Table>
      <p className="text-[12.5px] text-ink-3">Cost each spreads the amount over the free packs too. All amounts are before GST.</p>
      <Card className="grid gap-3 p-4 sm:grid-cols-3">
        <Field label="For branch" required>
          <Select value={branch} onValueChange={(v) => edit(() => setBranchId(v))} placeholder="Choose" options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} />
        </Field>
        <Field label="Needed by" optional>
          <DatePicker value={expectedDate} onChange={(v) => edit(() => setExpectedDate(v))} placeholder="Any date" />
        </Field>
        <Field label="Notes for the distributors" optional>
          <Input value={notes} maxLength={TRADE_ORDER_NOTES_MAX} onChange={(e) => edit(() => setNotes(e.target.value))} />
        </Field>
      </Card>
      <div className="flex flex-wrap items-end justify-between gap-4">
        <dl className="flex flex-col gap-1 text-[13px]" aria-live="polite" data-testid="market-totals">
          {current &&
            totals.map((t) => (
              <div key={t.supplierId} className="flex gap-3">
                <dt className="text-ink-3">{`${t.name}, ${t.lines} ${t.lines === 1 ? "medicine" : "medicines"}`}</dt>
                <dd className="font-mono tabular-nums text-ink">{formatMoney(t.total)}</dd>
              </div>
            ))}
          <div className="flex gap-3 font-medium text-ink">
            <dt>Total before GST</dt>
            <dd className="font-mono tabular-nums" data-testid="market-total">
              {current ? formatMoney(grandTotal(totals)) : "…"}
            </dd>
          </div>
        </dl>
        <Button type="submit" loading={place.isPending} disabled={!ready} data-testid="market-order">
          {totals.length > 1 ? `Place ${totals.length} orders` : "Place order"}
        </Button>
      </div>
    </form>
  );
}
