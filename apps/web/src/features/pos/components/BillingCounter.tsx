"use client";

import { useEffect, useRef, useState } from "react";
import { useSearchParams } from "next/navigation";
import type { PosBill, PosOptions } from "@meno/api-client";
import type { PosLineColumn } from "@meno/validation";
import { Button, Callout, Field, Input, Select, formatMoney } from "@meno/ui";
import { useCustomers } from "@/features/party/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { problemMessage } from "@/lib/problem";
import { billBody, canSellLoose, validPct, type CartLine } from "../cart";
import { usePosQuote, usePostBill } from "../queries";
import { PaymentDialog, type Payment } from "./PaymentDialog";
import { PosLineGrid } from "./PosLineGrid";
import { PosSearch } from "./PosSearch";
import { PosTotals } from "./PosTotals";

/** The bill being made: search adds lines, the server prices them, F9 takes the money and posts. */
export function BillingCounter({ branchId, options, columns }: { branchId: string | undefined; options: PosOptions; columns: PosLineColumn[] }) {
  const search = useRef<HTMLInputElement>(null);
  const billDiscount = useRef<HTMLInputElement>(null);
  const [lines, setLines] = useState<CartLine[]>([]);
  const [current, setCurrent] = useState("");
  const [discount, setDiscount] = useState("");
  const [customer, setCustomer] = useState({ id: "", name: "" });
  const [customerText, setCustomerText] = useState("");
  const [paying, setPaying] = useState(false);
  const [done, setDone] = useState<PosBill | null>(null);
  const key = useIdempotencyKey();
  const post = usePostBill();
  // A prescription picked on the prescription screen (POS-06): the server checks it covers what is billed.
  const prescriptionId = useSearchParams().get("prescription") ?? undefined;

  const priceable = billBody(branchId, lines, discount, customer.id, customer.name);
  const body = priceable && { ...priceable, prescriptionId };
  const debounced = useDebouncedValue(JSON.stringify(body), 150);
  const quoteBody = debounced === JSON.stringify(body) ? body : null;
  const quote = usePosQuote(quoteBody);
  const fresh = body !== null && quoteBody !== null && quote.data && !quote.isFetching && !quote.isError;

  const typed = useDebouncedValue(customerText.trim(), 200);
  const found = useCustomers({ q: typed, active: true }, 0);
  const matches = typed.length >= 2 && !customer.id ? (found.data?.items ?? []).slice(0, 5) : [];

  const change = (next: CartLine[]) => {
    setLines(next);
    setDone(null);
    key.reset();
    post.reset();
  };
  const update = (lineKey: string, patch: Partial<CartLine>) => change(lines.map((l) => (l.key === lineKey ? { ...l, ...patch } : l)));
  const remove = (lineKey: string) => {
    change(lines.filter((l) => l.key !== lineKey));
    search.current?.focus();
  };
  const step = (by: number) => {
    const line = lines.find((l) => l.key === current) ?? lines.at(-1);
    if (!line || !/^\d+$/.test(line.qty)) return;
    update(line.key, { qty: String(Math.max(1, Number(line.qty) + by)) });
  };
  const pay = () => {
    if (fresh) setPaying(true);
  };
  const clear = () => {
    change([]);
    setDiscount("");
    setCustomer({ id: "", name: "" });
    setCustomerText("");
  };

  const save = async (payments: Payment[]) => {
    if (!body) return;
    try {
      const bill = await post.mutateAsync({ body: { ...body, payments }, key: key.get() });
      clear();
      setPaying(false);
      setDone(bill);
      search.current?.focus();
    } catch {
      /* shown from post.error */
    }
  };

  // The counter's keys (docs/design/POS_KEYBOARD.md). The dialog has its own.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (paying) return;
      const typing = e.target instanceof HTMLInputElement || e.target instanceof HTMLTextAreaElement;
      const line = lines.find((l) => l.key === current) ?? lines.at(-1);
      if (e.key === "F2") search.current?.focus();
      else if (e.key === "F8") billDiscount.current?.focus();
      else if (e.key === "F9" || e.key === "F10") pay();
      else if (e.ctrlKey && e.key === "Delete" && line) remove(line.key);
      else if (e.ctrlKey && e.key.toLowerCase() === "l" && line && options.looseSale && canSellLoose(line.item)) update(line.key, { loose: !line.loose, qty: "1" });
      else if (!typing && (e.key === "+" || e.key === "-")) step(e.key === "+" ? 1 : -1);
      else return;
      e.preventDefault();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  });

  return (
    <div className="grid items-start gap-3 lg:grid-cols-[minmax(0,1fr)_300px]">
      <div className="flex min-w-0 flex-col gap-3">
        {done && (
          <Callout tone="info">
            <span data-testid="pos-done">
              Saved {done.docNo} · {formatMoney(done.grandTotal)} · {done.paymentLabel}
              {done.changeDue !== "0.00" && <> · give change {formatMoney(done.changeDue)}</>}.{" "}
              <a className="font-medium underline underline-offset-2" href={`/sales/invoices/detail/?id=${done.id}`}>Open the bill</a>
            </span>
          </Callout>
        )}
        <PosSearch
          ref={search}
          branchId={branchId}
          onPick={({ item, batch }) => {
            const existing = lines.find((l) => l.batch.id === batch.id && !l.loose && /^\d+$/.test(l.qty));
            if (existing) update(existing.key, { qty: String(Number(existing.qty) + 1) });
            else change([...lines, { key: crypto.randomUUID(), item, batch, qty: "1", loose: false, discountPct: "", fefoReason: "" }]);
            setCurrent(existing?.key ?? "");
          }}
        />
        <PosLineGrid
          lines={lines}
          priced={quote.data?.lines ?? []}
          visibleLineColumns={columns}
          looseAllowed={Boolean(options.looseSale)}
          onChange={update}
          onRemove={remove}
          onFocusLine={setCurrent}
        />
        {quote.isError && quoteBody && <Callout tone="critical">{problemMessage(quote.error, "Couldn't price the bill.")}</Callout>}
      </div>

      <div className="flex min-w-0 flex-col gap-3">
        <Field label="Customer" hint="Search a saved customer, or type a walk-in name.">
          <Input
            value={customer.id ? customer.name : customerText}
            maxLength={200}
            readOnly={Boolean(customer.id)}
            onChange={(e) => {
              setCustomerText(e.target.value);
              setCustomer({ id: "", name: e.target.value });
            }}
            data-testid="pos-customer"
          />
        </Field>
        {customer.id && <Button variant="outline" size="sm" onClick={() => { setCustomer({ id: "", name: "" }); setCustomerText(""); }}>Clear customer</Button>}
        {matches.length > 0 && (
          <ul className="rounded-panel border border-line bg-raised" aria-label="Matching customers">
            {matches.map((c) => (
              <li key={c.id}>
                <Button variant="ghost" size="sm" className="w-full justify-start" onClick={() => { setCustomer({ id: c.id!, name: c.name ?? "" }); setCustomerText(""); }}>
                  {c.name}
                </Button>
              </li>
            ))}
          </ul>
        )}
        <Field label="Bill discount % (F8)" error={validPct(discount) ? undefined : "Enter 0 to 100, up to 2 decimals."}>
          <Input ref={billDiscount} inputMode="decimal" className="text-right font-mono" value={discount} onChange={(e) => { setDiscount(e.target.value.trim()); key.reset(); }} data-testid="pos-bill-discount" />
        </Field>
        <PosTotals totals={lines.length > 0 ? quote.data?.totals : undefined} />
        <Button onClick={pay} disabled={!fresh} data-testid="pos-pay">Take payment (F9)</Button>
        {lines.length > 0 && <Button variant="outline" onClick={clear}>Clear bill</Button>}
      </div>

      {paying && (
        <PaymentDialog
          open
          onOpenChange={setPaying}
          onClosed={() => search.current?.focus()}
          total={quote.data?.totals?.grandTotal ?? "0"}
          tenders={options.tenders ?? []}
          hasCustomer={Boolean(customer.id)}
          pending={post.isPending}
          error={post.isError ? problemMessage(post.error, "Couldn't save the bill. Try again.") : null}
          onSave={(payments) => void save(payments)}
        />
      )}
    </div>
  );
}
