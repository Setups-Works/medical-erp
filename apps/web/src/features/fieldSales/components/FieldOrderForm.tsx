"use client";

import { useMemo, useRef, useState } from "react";
import { toast } from "sonner";
import { isApiError, type FieldCustomerSheet, type FieldItem } from "@marunthagam/api-client";
import { Button, Callout, Card, DatePicker, Field, Icon, Input, Table, TBody, Td, Th, THead, Tr, formatMoney, isoDateInZone } from "@marunthagam/ui";
import { FIELD_NOTES_MAX, TRADE_QTY_MESSAGE, fieldOrderForm, isTradeQty } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { useOnline } from "@/hooks/useOnline";
import { problemMessage } from "@/lib/problem";
import { useSessionUser } from "@/lib/session";
import type { FieldPriceChange, VisitLine } from "../device";
import { useFieldItems, useFieldQuote, useRecordVisit, useSavedDay } from "../queries";
import { describeChange, describeFieldItem, estimate, isUnreachable, requestLines, searchSaved } from "../utils";

/** The customer's usual medicines shown for one tap. */
const QUICK = 6;

type Props = { customer: { id: string; name: string }; branchId: string | undefined; sheet: FieldCustomerSheet | undefined; maxLines: number; onSaved: () => void };

/**
 * An order at the shop. Online it is priced by the API on every change. Without a connection it shows an estimate from the
 * prices on the phone and is priced when it is sent; what the customer was shown goes along, so a changed rate is never billed quietly.
 */
export function FieldOrderForm({ customer, branchId, sheet, maxLines, onSaved }: Props) {
  const user = useSessionUser();
  const online = useOnline() && user !== null;
  const saved = useSavedDay();
  const [text, setText] = useState("");
  const [lines, setLines] = useState<VisitLine[]>([]);
  const [expectedDate, setExpectedDate] = useState("");
  const [notes, setNotes] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [changes, setChanges] = useState<FieldPriceChange[]>([]);
  const search = useRef<HTMLInputElement>(null);
  const id = useIdempotencyKey();
  const record = useRecordVisit();

  const q = searchTerm(useDebouncedValue(text));
  const live = useFieldItems(customer.id, branchId, q, online);
  const fromPhone = !online || (live.isError && isUnreachable(live.error));
  const hits = fromPhone ? (q ? searchSaved(sheet, saved.data?.names ?? [], q) : undefined) : live.data?.items;

  const asked = useMemo(() => lines.filter((l) => isTradeQty(l.qty)).map((l) => ({ itemId: l.item.itemId ?? "", qty: l.qty.trim() })), [lines]);
  const settled = useDebouncedValue(asked);
  const quote = useFieldQuote(customer.id, branchId, settled, online);
  const estimated = !online || (quote.isError && isUnreachable(quote.error));
  const current = settled === asked && asked.length === lines.length && !quote.isFetching && !quote.isError && !quote.isPlaceholderData;
  const quoted = new Map((estimated || !asked.length ? [] : (quote.data?.lines ?? [])).map((l) => [l.item?.itemId, l]));
  const blocked = [...quoted.values()].some((l) => l.problem);
  const rough = estimate(lines);

  const edit = (change: () => void) => {
    id.reset();
    setError(null);
    setChanges([]);
    change();
  };

  const add = (item: FieldItem | undefined) => {
    if (!item) return;
    if (!fromPhone && !item.rate) return setError(`${item.name} has no rate for this customer. Ask the office to put it on their price list.`);
    if (lines.some((l) => l.item.itemId === item.itemId)) return setError(`${item.name} is already on the order. Change its quantity instead.`);
    if (lines.length >= maxLines) return setError(`An order can have up to ${maxLines} medicines. Send this one and start another.`);
    edit(() => setLines((x) => [...x, { item, qty: "1" }]));
    setText("");
    requestAnimationFrame(() => document.querySelector<HTMLInputElement>(`[data-line="${item.itemId}"]`)?.select());
  };

  const send = async () => {
    setError(null);
    const checked = fieldOrderForm.safeParse({ notes, expectedDate, lines: lines.map((l) => ({ itemId: l.item.itemId ?? "", qty: l.qty })) });
    if (!checked.success) return setError(checked.error.issues[0]?.message ?? "Check the order.");
    // What is on the screen now is what the customer agrees to.
    const shown = lines.map((l) => ({ ...l, item: quoted.get(l.item.itemId)?.item ?? l.item }));
    try {
      const r = await record.mutateAsync({
        userId: user?.id ?? saved.data?.userId ?? "",
        customerName: customer.name,
        lines: shown,
        estimate: estimated ? rough.total : quote.data?.total,
        request: { id: id.get(), customerId: customer.id, branchId, visitedAt: new Date().toISOString(), notes: checked.data.notes || undefined, takenOffline: false, expectedDate: expectedDate || undefined, lines: requestLines(shown) },
      });
      if (r.visit) toast.success(`Order ${r.visit.order?.orderNo} is with the office.`);
      else toast.success("Order saved on this phone. It is sent when you are online.");
      onSaved();
    } catch (e) {
      setError(problemMessage(e, "Couldn't save the order. Try again."));
      if (isApiError(e) && e.code === "FIELD_RATE_CHANGED") {
        setChanges(Array.isArray(e.problem.changes) ? (e.problem.changes as FieldPriceChange[]) : []);
        void quote.refetch();
      }
    }
  };

  const usual = (sheet?.usual ?? []).filter((i) => i.rate && !lines.some((l) => l.item.itemId === i.itemId)).slice(0, QUICK);
  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      data-testid="field-order-form"
      onSubmit={(e) => {
        e.preventDefault();
        void send();
      }}
    >
      {error && (
        <Callout tone="critical">
          {error}
          {changes.map((c) => (
            <span key={c.itemId} className="mt-1 block">{`${c.name}: ${describeChange(c)}.`}</span>
          ))}
        </Callout>
      )}
      <SearchPicker
        label="Add a medicine"
        placeholder="Search by name, salt or barcode"
        testId="field-items"
        text={text}
        onTextChange={setText}
        hits={hits?.map((i) => ({ id: i.itemId ?? "", title: i.name ?? "", code: i.code, detail: i.rate ? describeFieldItem(i) : fromPhone ? "Priced when the order is sent" : undefined, blocked: i.rate || fromPhone ? undefined : "No rate for this customer." }))}
        searching={!fromPhone && live.isFetching}
        active={Boolean(q)}
        error={!fromPhone && live.isError ? problemMessage(live.error, "Couldn't search just now.") : null}
        emptyText={fromPhone ? "Nothing by that name on this phone." : "Nothing by that name."}
        onPick={(picked) => add(hits?.find((i) => i.itemId === picked))}
        inputRef={search}
        floating
      />
      {usual.length > 0 && (
        <div className="flex flex-wrap items-center gap-2" data-testid="field-usual">
          <span className="text-[12.5px] text-ink-3">They often buy</span>
          {usual.map((i) => (
            <Button key={i.itemId} type="button" size="sm" variant="outline" onClick={() => add(i)}>
              {i.name}
            </Button>
          ))}
        </div>
      )}
      {!estimated && quote.isError && lines.length > 0 && <Callout tone="critical">{problemMessage(quote.error, "Couldn't price the order.")}</Callout>}
      {lines.length > 0 && (
        <>
          <Table aria-label="Order lines" data-testid="field-lines">
            <THead>
              <tr>
                <Th>Medicine</Th>
                <Th numeric>Qty</Th>
                <Th numeric className="hidden sm:table-cell">
                  Free
                </Th>
                <Th numeric>Amount</Th>
                <Th>
                  <span className="sr-only">Remove</span>
                </Th>
              </tr>
            </THead>
            <TBody>
              {lines.map((l) => {
                const p = quoted.get(l.item.itemId);
                const item = p?.item ?? l.item;
                const badQty = !isTradeQty(l.qty);
                const amount = p ? p.amount : estimated && !badQty && item.netRate ? estimate([{ item, qty: l.qty }]).total : undefined;
                return (
                  <Tr key={l.item.itemId}>
                    <Td className="py-1.5">
                      <span className="font-medium">{item.name}</span>
                      <span className="block text-[12px] text-ink-3">{[item.netRate ? `${formatMoney(item.netRate)} each` : estimated && "Priced when sent", item.freeScheme].filter(Boolean).join(" · ")}</span>
                      {p?.freeQty && p.freeQty !== "0" && <span className="block text-[12px] text-ink-3 sm:hidden">{`${p.freeQty} free`}</span>}
                      {p?.shortOfStock && <span className="block text-[12px] text-ink-3">{`Only ${item.stockQty} in stock.`}</span>}
                      {p?.problem && <span className="block text-[12px] text-critical">No rate for this customer. Remove it.</span>}
                      {badQty && (
                        <span role="alert" className="block text-[12px] text-critical">
                          {TRADE_QTY_MESSAGE}
                        </span>
                      )}
                    </Td>
                    <Td numeric>
                      <Input
                        data-line={l.item.itemId}
                        inputMode="decimal"
                        className="w-16 text-right sm:w-20"
                        aria-label={`Quantity of ${item.name}`}
                        aria-invalid={badQty}
                        value={l.qty}
                        onChange={(e) => edit(() => setLines((x) => x.map((y) => (y === l ? { ...y, qty: e.target.value } : y))))}
                        onKeyDown={(e) => {
                          if (e.key !== "Enter") return;
                          e.preventDefault();
                          search.current?.focus();
                        }}
                        data-testid="field-qty"
                      />
                    </Td>
                    <Td numeric className="hidden sm:table-cell">
                      {p?.freeQty ?? ""}
                    </Td>
                    <Td numeric>{amount ? formatMoney(amount) : ""}</Td>
                    <Td>
                      <Button type="button" size="icon" variant="ghost" aria-label={`Remove ${item.name}`} onClick={() => edit(() => setLines((x) => x.filter((y) => y !== l)))}>
                        <Icon name="x" />
                      </Button>
                    </Td>
                  </Tr>
                );
              })}
            </TBody>
          </Table>
          {(estimated ? (sheet?.offers ?? []) : (quote.data?.offers ?? [])).length > 0 && <Callout>{`Offers on the bill, settled on the invoice: ${(estimated ? sheet?.offers : quote.data?.offers)?.join("; ")}.`}</Callout>}
          {!estimated && current && quote.data?.overLimit && <Callout tone="warning">This order goes over their credit limit. The office may hold it until they pay.</Callout>}
          <Card className="grid gap-3 p-4 sm:grid-cols-2">
            <Field label="Needed by" optional>
              <DatePicker value={expectedDate} onChange={(v) => edit(() => setExpectedDate(v))} min={isoDateInZone("Asia/Kolkata")} placeholder="Any date" />
            </Field>
            <Field label="Notes" optional>
              <Input value={notes} maxLength={FIELD_NOTES_MAX} onChange={(e) => edit(() => setNotes(e.target.value))} />
            </Field>
          </Card>
          <div className="flex flex-wrap items-center justify-end gap-4">
            <p className="text-[14px] font-medium text-ink" aria-live="polite">
              {estimated ? "About, before GST" : "Total before GST"}{" "}
              <span className="ml-2 font-mono tabular-nums" data-testid="field-total">
                {estimated ? `${formatMoney(rough.total)}${rough.partial ? " +" : ""}` : current && quote.data ? formatMoney(quote.data.total) : "…"}
              </span>
            </p>
            <Button type="submit" loading={record.isPending} disabled={estimated ? false : !current || blocked} data-testid="field-send">
              {online ? "Send order" : "Save order"}
            </Button>
          </div>
        </>
      )}
    </form>
  );
}
