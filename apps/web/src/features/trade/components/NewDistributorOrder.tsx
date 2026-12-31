"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { toast } from "sonner";
import { isApiError, type TradeCatalogueItem, type TradeDistributor } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, DatePicker, Field, Input, Select, Table, TBody, Td, Th, THead, Tr, formatMoney } from "@marunthagam/ui";
import { TRADE_ORDER_NOTES_MAX, TRADE_QTY_MESSAGE, distributorOrderForm, isTradeQty } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useOrderOptions } from "@/features/purchase/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { useDistributorItems, useDistributorQuote, usePlaceOrder } from "../queries";
import { matchNote, stockText } from "../utils";
import { MatchItemDialog } from "./MatchItemDialog";

type LineState = { item: TradeCatalogueItem; qty: string };
const describe = (i: TradeCatalogueItem) =>
  [i.packLabel, i.manufacturer, i.netRate && `${formatMoney(i.netRate)} each`, i.discountName && `${i.discountPct}% off (${i.discountName})`, i.freeScheme, stockText(i)].filter(Boolean).join(" · ");

/**
 * One order to one distributor. Search shows their live rate, scheme and stock; the whole order is priced again by the API
 * on every change, and only that priced order can be sent. More than is in stock may be ordered: they decide what to send.
 */
export function NewDistributorOrder({ distributors, onPlaced }: { distributors: TradeDistributor[]; onPlaced: (id: string) => void }) {
  const options = useOrderOptions();
  const branches = options.data?.branches ?? [];
  const [connectionId, setConnectionId] = useState(distributors.length === 1 ? (distributors[0]?.id ?? "") : "");
  const [branchId, setBranchId] = useState("");
  const [expectedDate, setExpectedDate] = useState("");
  const [notes, setNotes] = useState("");
  const [lines, setLines] = useState<LineState[]>([]);
  const [text, setText] = useState("");
  const [matching, setMatching] = useState<TradeCatalogueItem | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [key, setKey] = useState(() => crypto.randomUUID());
  const search = useRef<HTMLInputElement>(null);

  const q = searchTerm(useDebouncedValue(text));
  const hits = useDistributorItems(connectionId, q);
  const priced = useMemo(() => lines.filter((l) => isTradeQty(l.qty)).map((l) => ({ distributorItemId: l.item.distributorItemId ?? "", qty: l.qty.trim() })), [lines]);
  const settled = useDebouncedValue(priced);
  const quote = useDistributorQuote(connectionId, settled);
  const place = usePlaceOrder();
  const branch = branchId || (branches.length === 1 ? (branches[0]?.id ?? "") : "");
  const current = settled === priced && priced.length === lines.length && !quote.isFetching && !quote.isError && !quote.isPlaceholderData;
  const quoted = new Map((priced.length ? (quote.data?.lines ?? []) : []).map((l) => [l.item?.distributorItemId, l]));
  const blocked = [...quoted.values()].some((l) => l.problem);

  // A new order is a new request; the same one retried keeps its key, so it can't be placed twice.
  useEffect(() => setKey(crypto.randomUUID()), [connectionId, branch, expectedDate, notes, priced]);

  const add = (id: string) => {
    const item = hits.data?.items?.find((i) => i.distributorItemId === id);
    if (!item) return;
    if (!item.rate) return setError(`${item.name} has no rate for you. Ask the distributor to put it on your price list.`);
    setError(null);
    if (lines.some((l) => l.item.distributorItemId === id)) return setError(`${item.name} is already on the order. Change its quantity instead.`);
    setLines((x) => [...x, { item, qty: "1" }]);
    setText("");
    if (item.match) requestAnimationFrame(() => document.querySelector<HTMLInputElement>(`[data-line="${id}"]`)?.select());
    else setMatching(item);
  };

  const send = async () => {
    setError(null);
    const body = { branchId: branch, expectedDate, notes, lines: priced };
    const checked = distributorOrderForm.safeParse(body);
    if (!checked.success) return setError(checked.error.issues[0]?.message ?? "Check the order.");
    if (!current || !quote.data?.quoteRef) return;
    try {
      const o = await place.mutateAsync({ body: { connectionId, branchId: branch, expectedDate: expectedDate || undefined, notes: checked.data.notes || undefined, quoteRef: quote.data.quoteRef, lines: priced }, idempotencyKey: key });
      if (o.status === "WAITING") toast.info("Saved, but not with the distributor yet.");
      else toast.success(`Sent to ${o.distributorName}. Their number is ${o.salesOrderNo}.`);
      onPlaced(o.id ?? "");
    } catch (e) {
      setError(problemMessage(e, "Couldn't send the order. Try again."));
      if (isApiError(e) && e.code === "TRADE_RATE_CHANGED") void quote.refetch();
    }
  };

  return (
    <form
      className="flex flex-col gap-4"
      noValidate
      onSubmit={(e) => {
        e.preventDefault();
        void send();
      }}
      data-testid="trade-order-form"
    >
      {error && <Callout tone="critical">{error}</Callout>}
      {options.isError && <Callout tone="critical">{problemMessage(options.error, "Couldn't load your branches.")}</Callout>}
      <Card className="grid gap-3 p-4 sm:grid-cols-3">
        <Field label="Distributor" required>
          <Select value={connectionId} onValueChange={(v) => { setConnectionId(v); setLines([]); setText(""); }} placeholder="Choose" options={distributors.map((d) => ({ value: d.id ?? "", label: d.name ?? "" }))} />
        </Field>
        <Field label="For branch" required>
          <Select value={branch} onValueChange={setBranchId} placeholder="Choose" options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} />
        </Field>
        <Field label="Needed by" optional>
          <DatePicker value={expectedDate} onChange={setExpectedDate} placeholder="Any date" />
        </Field>
        <Field label="Notes for the distributor" optional className="sm:col-span-3">
          <Input value={notes} maxLength={TRADE_ORDER_NOTES_MAX} onChange={(e) => setNotes(e.target.value)} />
        </Field>
      </Card>
      {connectionId && (
        <SearchPicker
          label="Add a medicine"
          placeholder="Search the distributor's medicines by name, salt or barcode"
          testId="trade-items"
          text={text}
          onTextChange={setText}
          hits={hits.data?.items?.map((i) => ({ id: i.distributorItemId ?? "", title: i.name ?? "", code: i.code, detail: describe(i), blocked: i.rate ? undefined : "No rate for you. Ask them to put it on your price list." }))}
          searching={hits.isFetching}
          active={Boolean(q)}
          error={hits.isError ? problemMessage(hits.error, "Couldn't reach the distributor's list.") : null}
          emptyText="They have nothing by that name."
          onPick={add}
          inputRef={search}
          floating
        />
      )}
      {quote.isError && lines.length > 0 && (
        <Callout
          tone="critical"
          action={
            <Button type="button" variant="outline" size="sm" onClick={() => void quote.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(quote.error, "Couldn't price the order.")}
        </Callout>
      )}
      {lines.length > 0 && (
        <div className="overflow-x-auto">
          <Table aria-label="Order lines" data-testid="trade-lines">
            <THead>
              <tr>
                <Th>Medicine</Th>
                <Th numeric>Qty</Th>
                <Th numeric>Free</Th>
                <Th numeric>Rate</Th>
                <Th numeric>Disc %</Th>
                <Th numeric>Amount</Th>
                <Th>
                  <span className="sr-only">Remove</span>
                </Th>
              </tr>
            </THead>
            <TBody>
              {lines.map((l) => {
                const id = l.item.distributorItemId ?? "";
                const p = quoted.get(id);
                const item = p?.item ?? l.item;
                const note = matchNote(item);
                const badQty = !isTradeQty(l.qty);
                return (
                  <Tr key={id}>
                    <Td>
                      <span className="font-medium text-ink">{item.name}</span>
                      <span className="flex flex-wrap items-center gap-2 text-[12px] text-ink-3">
                        {item.match ? <>Yours: {item.match.name}</> : <Badge tint="amber">Not matched</Badge>}
                        <Button type="button" size="sm" variant="ghost" onClick={() => setMatching(item)} aria-label={`Match ${item.name}`}>
                          {item.match ? "Change" : "Match"}
                        </Button>
                      </span>
                      {note && <span className="block text-[12px] text-ink-3">{note}</span>}
                      {p?.shortOfStock && <span className="block text-[12px] text-ink-3">{stockText(item)}. They may send less.</span>}
                      {p?.problem === "NO_RATE" && <span className="block text-[12px] text-critical">No rate for you any more. Remove it.</span>}
                      {badQty && (
                        <span role="alert" className="block text-[12px] text-critical">
                          {TRADE_QTY_MESSAGE}
                        </span>
                      )}
                    </Td>
                    <Td numeric>
                      <Input
                        data-line={id}
                        inputMode="decimal"
                        className="w-24 text-right"
                        aria-label={`Quantity of ${item.name}`}
                        aria-invalid={badQty}
                        value={l.qty}
                        onChange={(e) => setLines((x) => x.map((y) => (y === l ? { ...y, qty: e.target.value } : y)))}
                        onKeyDown={(e) => {
                          if (e.key !== "Enter") return;
                          e.preventDefault();
                          search.current?.focus();
                        }}
                        data-testid="trade-qty"
                      />
                    </Td>
                    <Td numeric>{p?.freeQty ?? ""}</Td>
                    <Td numeric>{item.rate ? formatMoney(item.rate) : ""}</Td>
                    <Td numeric>{item.discountPct}</Td>
                    <Td numeric>{p?.amount ? formatMoney(p.amount) : ""}</Td>
                    <Td>
                      <Button type="button" size="sm" variant="ghost" aria-label={`Remove ${item.name}`} onClick={() => setLines((x) => x.filter((y) => y !== l))}>
                        Remove
                      </Button>
                    </Td>
                  </Tr>
                );
              })}
            </TBody>
          </Table>
        </div>
      )}
      {lines.length > 0 && (quote.data?.offers ?? []).length > 0 && <Callout>Their offers on the bill, settled on the invoice: {quote.data?.offers?.join("; ")}.</Callout>}
      <div className="flex flex-wrap items-center justify-end gap-4">
        {lines.length > 0 && (
          <p className="text-[14px] font-medium text-ink" aria-live="polite">
            Total before GST <span className="ml-2 font-mono tabular-nums" data-testid="trade-total">{current && quote.data ? formatMoney(quote.data.total) : "…"}</span>
          </p>
        )}
        <Button type="submit" loading={place.isPending} disabled={!lines.length || !current || blocked} data-testid="trade-send">
          Send order
        </Button>
      </div>
      <MatchItemDialog
        connectionId={connectionId}
        item={matching}
        onClose={() => setMatching(null)}
        onMatched={(m) => setLines((x) => x.map((l) => (l.item.distributorItemId === m.distributorItemId ? { ...l, item: m } : l)))}
      />
    </form>
  );
}
