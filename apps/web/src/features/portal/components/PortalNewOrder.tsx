"use client";

import { useMemo, useRef, useState } from "react";
import { toast } from "sonner";
import { isApiError, type PortalItem } from "@marunthagam/api-client";
import { Button, Callout, Card, DatePicker, Field, Input, Table, TBody, Td, Th, THead, Tr, formatMoney, isoDateInZone } from "@marunthagam/ui";
import { TRADE_ORDER_NOTES_MAX, TRADE_QTY_MESSAGE, isTradeQty, portalOrderForm } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { problemMessage } from "@/lib/problem";
import { usePlacePortalOrder, usePortalItems, usePortalQuote, useSessionEnd } from "../queries";
import { describeItem, portalStock } from "../utils";

type Line = { item: PortalItem; qty: string };

/**
 * One order. Search shows this shop's own rate, scheme and stock; the whole order is priced again by the API on every
 * change and only that priced order can be sent. More than is in stock may be ordered: the distributor decides.
 */
export function PortalNewOrder({ distributor, maxLines, onPlaced }: { distributor: string; maxLines: number; onPlaced: (id: string) => void }) {
  const [text, setText] = useState("");
  const [lines, setLines] = useState<Line[]>([]);
  const [expectedDate, setExpectedDate] = useState("");
  const [notes, setNotes] = useState("");
  const [error, setError] = useState<string | null>(null);
  const search = useRef<HTMLInputElement>(null);
  const key = useIdempotencyKey();

  const q = searchTerm(useDebouncedValue(text));
  const hits = usePortalItems(q);
  const asked = useMemo(() => lines.filter((l) => isTradeQty(l.qty)).map((l) => ({ itemId: l.item.itemId ?? "", qty: l.qty.trim() })), [lines]);
  const settled = useDebouncedValue(asked);
  const quote = usePortalQuote(settled);
  const place = usePlacePortalOrder();
  useSessionEnd(hits.error, quote.error, place.error);
  const current = settled === asked && asked.length === lines.length && !quote.isFetching && !quote.isError && !quote.isPlaceholderData;
  const quoted = new Map((asked.length ? (quote.data?.lines ?? []) : []).map((l) => [l.item?.itemId, l]));
  const blocked = [...quoted.values()].some((l) => l.problem);

  // Any change makes a new request; the same order retried keeps its key, so it can't be placed twice.
  const edit = (change: () => void) => {
    key.reset();
    setError(null);
    change();
  };

  const add = (id: string) => {
    const item = hits.data?.items?.find((i) => i.itemId === id);
    if (!item) return;
    if (!item.rate) return setError(`${item.name} has no rate for you yet. Ask ${distributor} for it.`);
    if (lines.some((l) => l.item.itemId === id)) return setError(`${item.name} is already on the order. Change its quantity instead.`);
    if (lines.length >= maxLines) return setError(`An order can have up to ${maxLines} medicines. Send this one and start another.`);
    edit(() => setLines((x) => [...x, { item, qty: "1" }]));
    setText("");
    requestAnimationFrame(() => document.querySelector<HTMLInputElement>(`[data-line="${id}"]`)?.select());
  };

  const send = async () => {
    setError(null);
    const checked = portalOrderForm.safeParse({ expectedDate, notes, lines: asked });
    if (!checked.success) return setError(checked.error.issues[0]?.message ?? "Check the order.");
    if (!current || !quote.data?.quoteRef) return;
    try {
      const o = await place.mutateAsync({ idempotencyKey: key.get(), body: { expectedDate: expectedDate || undefined, notes: checked.data.notes || undefined, quoteRef: quote.data.quoteRef, lines: asked } });
      key.reset();
      setLines([]);
      setNotes("");
      setExpectedDate("");
      toast.success(`Order ${o.orderNo} is with ${distributor}.`);
      onPlaced(o.id ?? "");
    } catch (e) {
      setError(problemMessage(e, "Couldn't send the order. Try again."));
      if (isApiError(e) && e.code === "TRADE_RATE_CHANGED") {
        key.reset();
        void quote.refetch();
      }
    }
  };

  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      data-testid="portal-order-form"
      onSubmit={(e) => {
        e.preventDefault();
        void send();
      }}
    >
      {error && <Callout tone="critical">{error}</Callout>}
      <SearchPicker
        label="Add a medicine"
        placeholder="Search by name, salt or barcode"
        testId="portal-items"
        text={text}
        onTextChange={setText}
        hits={hits.data?.items?.map((i) => ({ id: i.itemId ?? "", title: i.name ?? "", code: i.code, detail: describeItem(i), blocked: i.rate ? undefined : `No rate for you yet. Ask ${distributor}.` }))}
        searching={hits.isFetching}
        active={Boolean(q)}
        error={hits.isError ? problemMessage(hits.error, "Couldn't search just now.") : null}
        emptyText="Nothing by that name."
        onPick={add}
        inputRef={search}
        floating
      />
      {lines.length === 0 && <p className="py-6 text-center text-[13.5px] text-ink-3">Search for a medicine to start your order.</p>}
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
        <>
          <Table aria-label="Order lines" data-testid="portal-lines">
            <THead>
              <tr>
                <Th>Medicine</Th>
                <Th numeric>Qty</Th>
                <Th numeric>Free</Th>
                <Th numeric>Net rate</Th>
                <Th numeric>Amount</Th>
                <Th>
                  <span className="sr-only">Remove</span>
                </Th>
              </tr>
            </THead>
            <TBody>
              {lines.map((l) => {
                const id = l.item.itemId ?? "";
                const p = quoted.get(id);
                const item = p?.item ?? l.item;
                const badQty = !isTradeQty(l.qty);
                return (
                  <Tr key={id}>
                    <Td className="py-1.5">
                      <span className="font-medium">{item.name}</span>
                      <span className="block text-[12px] text-ink-3">{[item.packLabel, item.freeScheme].filter(Boolean).join(" · ")}</span>
                      {p?.shortOfStock && <span className="block text-[12px] text-ink-3">{`${portalStock(item)}. They may send less.`}</span>}
                      {p?.problem && <span className="block text-[12px] text-critical">No rate for you any more. Remove it.</span>}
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
                        className="w-20 text-right"
                        aria-label={`Quantity of ${item.name}`}
                        aria-invalid={badQty}
                        value={l.qty}
                        onChange={(e) => edit(() => setLines((x) => x.map((y) => (y === l ? { ...y, qty: e.target.value } : y))))}
                        onKeyDown={(e) => {
                          if (e.key !== "Enter") return;
                          e.preventDefault();
                          search.current?.focus();
                        }}
                        data-testid="portal-qty"
                      />
                    </Td>
                    <Td numeric>{p?.freeQty ?? ""}</Td>
                    <Td numeric>{item.netRate ? formatMoney(item.netRate) : ""}</Td>
                    <Td numeric>{p?.amount ? formatMoney(p.amount) : ""}</Td>
                    <Td>
                      <Button type="button" size="sm" variant="ghost" aria-label={`Remove ${item.name}`} onClick={() => edit(() => setLines((x) => x.filter((y) => y !== l)))}>
                        Remove
                      </Button>
                    </Td>
                  </Tr>
                );
              })}
            </TBody>
          </Table>
          {(quote.data?.offers ?? []).length > 0 && <Callout>{`Offers on the bill, settled on the invoice: ${quote.data?.offers?.join("; ")}.`}</Callout>}
          <Card className="grid gap-3 p-4 sm:grid-cols-2">
            <Field label="Needed by" optional>
              <DatePicker value={expectedDate} onChange={(v) => edit(() => setExpectedDate(v))} min={isoDateInZone("Asia/Kolkata")} placeholder="Any date" />
            </Field>
            <Field label="Notes" optional>
              <Input value={notes} maxLength={TRADE_ORDER_NOTES_MAX} onChange={(e) => edit(() => setNotes(e.target.value))} />
            </Field>
          </Card>
          <div className="flex flex-wrap items-center justify-end gap-4">
            <p className="text-[14px] font-medium text-ink" aria-live="polite">
              Total before GST{" "}
              <span className="ml-2 font-mono tabular-nums" data-testid="portal-total">
                {current && quote.data ? formatMoney(quote.data.total) : "…"}
              </span>
            </p>
            <Button type="submit" loading={place.isPending} disabled={!current || blocked} data-testid="portal-send">
              Send order
            </Button>
          </div>
        </>
      )}
    </form>
  );
}
