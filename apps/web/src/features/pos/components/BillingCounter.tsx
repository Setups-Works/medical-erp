"use client";

import { useEffect, useRef, useState } from "react";
import { useSearchParams } from "next/navigation";
import type { PosBill, PosOptions } from "@meno/api-client";
import type { PosLineColumn } from "@meno/validation";
import { isApiError } from "@meno/api-client";
import { Button, Callout, Field, Input, Select, formatMoney } from "@meno/ui";
import { toast } from "sonner";
import { usePermissions } from "@/hooks/usePermissions";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { problemMessage } from "@/lib/problem";
import { billBody, canSellLoose, validPct, type CartLine } from "../cart";
import { useAskDiscountApproval, usePosQuote, usePostBill } from "../queries";
import { keepBillForLater } from "../offlineQueue";
import { PaymentDialog, type Payment } from "./PaymentDialog";
import { PosCustomerPicker } from "./PosCustomerPicker";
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
  // Bumped when a bill is saved or cleared, so the picker forgets its customer too.
  const [round, setRound] = useState(0);
  const permissions = usePermissions();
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
  // The bill's own id once a manager was asked about its discount (POS-21); any edit starts a new bill, so the ask is forgotten.
  const [asked, setAsked] = useState<{ key: string; percent: string } | null>(null);
  const ask = useAskDiscountApproval();
  const quote = usePosQuote(quoteBody, asked?.key);
  const fresh = body !== null && quoteBody !== null && quote.data && !quote.isFetching && !quote.isError;

  const change = (next: CartLine[]) => {
    setLines(next);
    setDone(null);
    setAsked(null);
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
    setRound((n) => n + 1);
  };

  const save = async (payments: Payment[]) => {
    if (!body) return;
    const request = { ...body, payments, branchId: body.branchId ?? branchId };
    const billKey = key.get();
    try {
      const bill = await post.mutateAsync({ body: request, key: billKey });
      clear();
      setPaying(false);
      setDone(bill);
      search.current?.focus();
    } catch (error) {
      if (!(await keepBillForLater(error, request, billKey))) return; // shown from post.error
      clear();
      setPaying(false);
      toast.success("Saved on this computer. It will be sent and numbered when the connection returns.");
      search.current?.focus();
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
          onPickBundle={(bundle) => {
            // A kit adds one line per component (first-expiry batch), so stock comes off the components and each is taxed as itself (CAT-26).
            const added: CartLine[] = (bundle.parts ?? []).flatMap((p) => {
              const batch = p.item?.batches?.[0];
              return batch && p.item ? [{ key: crypto.randomUUID(), item: p.item, batch, qty: p.qty ?? "1", loose: false, discountPct: "", fefoReason: "", bundle: bundle.name }] : [];
            });
            if (added.length > 0) change([...lines, ...added]);
          }}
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
        {quote.isError && quoteBody && isApiError(quote.error) && quote.error.code === "SALES_POS_DISCOUNT_ABOVE_LIMIT" && permissions.has("approval.discount.request") && (
          <Callout tone="info" data-testid="discount-approval">
            {asked ? (
              <span data-testid="discount-approval-waiting">Waiting for a manager to approve a discount of {asked.percent}% on this bill. Don&rsquo;t change the bill: it prices as soon as it is approved.</span>
            ) : (
              <span className="flex flex-wrap items-center gap-2">
                This discount is above your limit.
                <Button
                  size="sm"
                  variant="outline"
                  loading={ask.isPending}
                  data-testid="discount-approval-ask"
                  onClick={() => {
                    const percent = highestDiscount(lines, discount);
                    const billKey = key.get();
                    ask.mutate({ billKey, branchId, percent }, { onSuccess: () => setAsked({ key: billKey, percent }), onError: (e) => toast.error(problemMessage(e, "Couldn’t ask for approval.")) });
                  }}
                >
                  Ask a manager to approve
                </Button>
              </span>
            )}
          </Callout>
        )}
      </div>

      <div className="flex min-w-0 flex-col gap-3">
        {permissions.has("party.customer.view") && (
          <PosCustomerPicker key={round} onPick={(c) => { setCustomer(c ?? { id: "", name: "" }); key.reset(); }} />
        )}
        {!customer.id && (
          <Field label="Walk-in name (optional)">
            <Input value={customer.name} maxLength={200} onChange={(e) => { setCustomer({ id: "", name: e.target.value }); key.reset(); }} data-testid="pos-walk-in-name" />
          </Field>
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

/** The largest discount on any line, the line's and the bill's combined (percent arithmetic only), rounded up to 2 decimals so the approval covers it. */
function highestDiscount(lines: CartLine[], billPct: string): string {
  const bill = Number(billPct || "0");
  const best = lines.reduce((m, l) => {
    const p = Number(l.discountPct || "0");
    return Math.max(m, p + bill - (p * bill) / 100);
  }, bill);
  const hundredths = Math.ceil(best * 100);
  return `${Math.floor(hundredths / 100)}.${String(hundredths % 100).padStart(2, "0")}`;
}
