"use client";

import { useEffect, useRef, useState } from "react";
import { isApiError, isNoAnswerStatus, type PosBill, type PosItem, type PosOptions } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Kbd, formatMoney } from "@marunthagam/ui";
import { toast } from "sonner";
import { billBody, validPct, type CartLine, type PosBatchRef } from "@/features/pos/cart";
import { RazorpayQr, type RazorpayQrHandle } from "@/features/pos/components/RazorpayQr";
import { SafetyDialog } from "@/features/pos/components/SafetyDialog";
import { AMOUNT, CARD, machinesAt, onlyMachine, tenderPayments, upiLink, type Tender } from "@/features/pos/payment";
import { usePosQuote, usePosSafety, usePostBill } from "@/features/pos/queries";
import { warnPaid } from "@/features/pos/warnPaid";
import { InvoiceQr } from "@/features/sales/components/InvoiceQr";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { problemMessage } from "@/lib/problem";
import { useSessionUser } from "@/lib/session";
import { useReachable } from "@/stores/connection";
import { usePractising } from "@/stores/practice";
import { CardMachineSelect } from "@/features/pos/components/CardMachineSelect";
import { enqueue, queueBlock, useQueuedBills } from "../queue";
import { QuickFind } from "./QuickFind";
import { QuickLine } from "./QuickLine";
import { ReceiptDialog } from "./ReceiptDialog";
import { WaitingBills } from "./WaitingBills";

/** Credit needs a saved customer and a voucher its code: both stay on the counter screen. */
const COUNTER_ONLY = ["CREDIT", "VOUCHER"];

/** The phone's bill: medicines, payment, save. F2 goes to the search box, F10 saves. */
export function QuickCounter({ branchId, options }: { branchId: string | undefined; options: PosOptions }) {
  const tenders = (options.tenders ?? []).filter((t) => !COUNTER_ONLY.includes(t.code ?? ""));
  const machines = machinesAt(options, branchId);
  const blank: Tender = { code: tenders[0]?.code ?? "", received: "", reference: "" };
  const [lines, setLines] = useState<CartLine[]>([]);
  const [discount, setDiscount] = useState("");
  const [name, setName] = useState("");
  const [askName, setAskName] = useState(false);
  const [tender, setTender] = useState<Tender>(blank);
  const [billNo, setBillNo] = useState(0);
  const razorpay = useRef<RazorpayQrHandle>(null);
  const [confirmed, setConfirmed] = useState<string[]>([]);
  const [safetyOpen, setSafetyOpen] = useState<"view" | "save" | null>(null);
  const [saved, setSaved] = useState<PosBill | null>(null);
  const [kept, setKept] = useState("");
  const [notKept, setNotKept] = useState("");
  const search = useRef<HTMLInputElement>(null);
  const key = useIdempotencyKey();
  const post = usePostBill();
  const user = useSessionUser();
  const waiting = useQueuedBills(user);
  const reachable = useReachable();
  const practising = usePractising();

  const body = billBody(branchId, lines, discount, "", name);
  const debounced = useDebouncedValue(JSON.stringify(body), 150);
  const quoteBody = debounced === JSON.stringify(body) ? body : null;
  const quote = usePosQuote(quoteBody);
  // A new bill whose price can't be fetched (no connection) must not show, or keep, the previous bill's total.
  const fresh = body !== null && quoteBody !== null && quote.data && !quote.isPlaceholderData && !quote.isFetching && !quote.isError;
  const total = fresh ? quote.data.totals?.grandTotal : undefined;
  const tendered = tenderPayments(tender, total ?? "0", false);
  const canSave = total !== undefined && "payments" in tendered && !post.isPending;
  const itemIds = [...new Set(lines.map((l) => l.item.id ?? ""))].sort();
  const safety = usePosSafety("", itemIds, options.safetyMode !== "OFF");
  const warnings = itemIds.length === 0 ? [] : (safety.data?.warnings ?? []);
  const unread = warnings.filter((w) => !confirmed.includes(w.key ?? ""));

  const focusSearch = () => search.current?.focus();
  /** Any change to the bill is a new bill to the server: a new Idempotency-Key and no earlier error. */
  const edited = () => {
    key.reset();
    post.reset();
    setKept("");
    setNotKept("");
  };
  const change = (next: CartLine[]) => {
    setLines(next);
    edited();
  };
  const clear = () => {
    change([]);
    setDiscount("");
    setName("");
    setAskName(false);
    setTender(blank);
    setBillNo((n) => n + 1);
    setConfirmed([]);
  };
  const add = (item: PosItem, batch: PosBatchRef) => {
    const existing = lines.find((l) => l.batch.id === batch.id && !l.loose && /^\d+$/.test(l.qty));
    if (existing) return change(lines.map((l) => (l === existing ? { ...l, qty: String(Number(l.qty) + 1) } : l)));
    change([...lines, { key: crypto.randomUUID(), item, batch, qty: "1", loose: false, discountPct: "", fefoReason: "" }]);
  };

  /** Save: a UPI bill goes to the Razorpay QR first, when that is on. */
  const saveNow = () => {
    if (canSave && tender.code === "UPI" && razorpay.current?.ask()) return;
    void save();
  };
  const onPaid = (paid: string, reference: string) => {
    const next: Tender = { code: "UPI", received: "", reference, paid };
    setTender(next);
    edited();
    void save(confirmed, tenderPayments(next, total ?? "0", false));
  };

  const save = async (read = confirmed, paying = tendered) => {
    if (!body || total === undefined || post.isPending || !("payments" in paying)) return;
    if (warnings.some((w) => !read.includes(w.key ?? ""))) return setSafetyOpen("save");
    const request = { ...body, payments: paying.payments, safetyConfirmed: read.length > 0 ? read : undefined };
    const billKey = key.get();
    setNotKept("");
    try {
      const bill = await post.mutateAsync({ body: request, key: billKey });
      clear();
      setSaved(bill);
    } catch (error) {
      if (!isApiError(error)) return;
      if (error.code === "SALES_POS_PATIENT_NAME_REQUIRED") return setAskName(true);
      if (error.code === "SALES_POS_SAFETY_UNCONFIRMED") {
        const latest = await safety.refetch();
        if (latest.data?.warnings?.length) {
          setConfirmed([]);
          setSafetyOpen("save");
        }
        return;
      }
      if (!isNoAnswerStatus(error.status)) return;
      // The server refuses a bill with an unconfirmed warning, and a kept bill has nobody to confirm one.
      const unchecked = options.safetyMode !== "OFF" && (!safety.data || safety.isPlaceholderData);
      const block = practising ? "Practice bills are never kept on the phone." : unchecked ? "Its safety check hasn't been made yet." : queueBlock(request, quote.data);
      if (block || !user?.id || !user.tenantId || !total) return setNotKept(block ?? "Sign in again to save this bill.");
      if (!enqueue({ key: billKey, userId: user.id, tenantId: user.tenantId, queuedAt: new Date().toISOString(), total, body: request })) {
        return setNotKept("This phone wouldn't keep the bill. Stay on this screen and save it when the connection returns.");
      }
      clear();
      setKept(total);
    }
  };

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (saved || safetyOpen || e.defaultPrevented) return;
      if (e.key === "F2") focusSearch();
      else if (e.key === "F10") {
        if (!e.repeat) saveNow();
      } else return;
      e.preventDefault();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  });

  const due = "payments" in tendered && /[1-9]/.test(tendered.change) ? tendered.change : "";
  const link = tender.code === "UPI" ? upiLink(options.upiId, options.upiName, total) : null;
  const plainQr = link ? <div className="self-center" data-testid="quick-upi-qr"><InvoiceQr value={link} size={160} label={`UPI QR code for ${formatMoney(total)}`} /></div> : null;
  const rule = post.isError && !(isApiError(post.error) && isNoAnswerStatus(post.error.status));

  return (
    <div className="grid gap-5 lg:grid-cols-[minmax(0,1fr)_360px] lg:items-start" data-testid="quick-bill">
      <div className="flex min-w-0 flex-col gap-3">
        {!reachable && (
          <Callout tone="warning">
            <span data-testid="quick-offline">No connection. New prices can&rsquo;t be worked out. A bill already priced can still be saved: it is kept on this phone and sent later. Keep this page open; Marunthagam doesn&rsquo;t open without a connection on a phone.</span>
          </Callout>
        )}
        <WaitingBills bills={waiting} />
        <QuickFind ref={search} branchId={branchId} onPick={add} />
      </div>

      <section aria-label="Bill" className="flex min-w-0 flex-col gap-3">
        {kept && <Callout tone="warning"><span role="status" data-testid="quick-kept">Kept on this phone: {formatMoney(kept)}. It gets its bill number, and can be printed from Sales invoices, once it is sent.</span></Callout>}
        {lines.length === 0 ? (
          <p className="rounded-tile border border-dashed border-line-2 px-3 py-6 text-center text-[13px] text-ink-3" data-testid="quick-empty">No medicines yet. Search or scan to start a bill.</p>
        ) : (
          <ul className="flex flex-col divide-y divide-line border-y border-line">
            {lines.map((line, i) => (
              <QuickLine
                key={line.key}
                line={line}
                amount={fresh ? quote.data.lines?.[i]?.total : undefined}
                looseSale={Boolean(options.looseSale)}
                onChange={(patch) => change(lines.map((l) => (l.key === line.key ? { ...l, ...patch } : l)))}
                onRemove={() => { change(lines.filter((l) => l.key !== line.key)); focusSearch(); }}
              />
            ))}
          </ul>
        )}
        {quote.isError && quoteBody && <Callout tone="critical"><span data-testid="quick-price-problem">{problemMessage(quote.error, "Couldn't price the bill.")}</span></Callout>}
        {lines.length > 0 && (
          <>
            <Field label="Bill discount %">
              <Input inputMode="decimal" value={discount} placeholder="0" aria-invalid={!validPct(discount)} onChange={(e) => { setDiscount(e.target.value.trim()); edited(); }} />
            </Field>
            {askName && (
              <Field label="Patient's name" hint="Needed for the schedule register.">
                <Input value={name} maxLength={200} onChange={(e) => { setName(e.target.value); edited(); }} data-testid="quick-name" />
              </Field>
            )}
            <p className="flex items-baseline justify-between text-ink">
              <span className="font-medium">Total</span>
              <span className="font-mono text-[24px] font-semibold tabular-nums" data-testid="quick-total">{total === undefined ? "–" : formatMoney(total)}</span>
            </p>
            <div role="group" aria-label="Payment" className="grid grid-cols-3 gap-2">
              {tenders.map((t) => (
                <Button key={t.code} type="button" variant={tender.code === t.code ? "default" : "outline"} className="h-11" aria-pressed={tender.code === t.code} disabled={Boolean(tender.paid) && tender.code !== t.code} onClick={() => { if (tender.paid) return; setTender({ code: t.code ?? "", received: "", reference: "", terminalId: t.code === CARD ? onlyMachine(machines) : undefined }); edited(); }}>
                  {t.label}
                </Button>
              ))}
            </div>
            {tender.code === "CASH" ? (
              <Field label="Cash received" hint="Leave empty for the exact amount.">
                <Input inputMode="decimal" value={tender.received} aria-invalid={tender.received !== "" && !AMOUNT.test(tender.received)} onChange={(e) => { setTender({ ...tender, received: e.target.value.trim() }); edited(); }} data-testid="quick-received" />
              </Field>
            ) : (
              <>
                {tender.code === "UPI" && (reachable && !practising
                  ? <RazorpayQr key={billNo} ref={razorpay} branchId={branchId} total={total} paid={tender.paid} reference={tender.reference} onPaid={onPaid} onSkip={() => void save()} fallback={plainQr} />
                  : plainQr)}
                {tender.code === CARD && <CardMachineSelect machines={machines} value={tender.terminalId} onChange={(terminalId) => { setTender({ ...tender, terminalId }); edited(); }} />}
                <Field label="Reference (optional)">
                  <Input value={tender.reference} maxLength={40} readOnly={Boolean(tender.paid)} onChange={(e) => { setTender({ ...tender, reference: e.target.value }); edited(); }} />
                </Field>
              </>
            )}
            {due && <p className="text-[15px] font-medium text-ink">Change {formatMoney(due)}</p>}
            {total !== undefined && "problem" in tendered && <p role="alert" className="text-[12.5px] text-critical">{tendered.problem}</p>}
          </>
        )}
        {warnings.length > 0 && (
          <Callout tone={unread.length > 0 ? "warning" : "info"} action={<Button size="sm" variant="outline" onClick={() => setSafetyOpen("view")}>{unread.length > 0 ? "Review" : "See again"}</Button>}>
            {unread.length > 0 ? `${unread.length} safety ${unread.length === 1 ? "warning" : "warnings"} to check.` : "Safety warnings confirmed."}
          </Callout>
        )}
        {rule && <Callout tone="critical"><span data-testid="quick-save-error">{problemMessage(post.error, "Couldn't save the bill.")} <a className="underline underline-offset-2" href="/sales/pos/">Prescriptions and customers are on the counter screen.</a></span></Callout>}
        {notKept && <Callout tone="critical"><span data-testid="quick-not-kept">Not saved: no connection. {notKept} Press Save again when connected; it won&rsquo;t be billed twice.</span></Callout>}
        <Button className="h-12 text-[15px]" onClick={saveNow} disabled={!canSave} loading={post.isPending} data-testid="quick-save">
          Save bill <Kbd className="text-paper">F10</Kbd>
        </Button>
        {lines.length > 0 && <Button variant="link" className="self-center text-[12px]" onClick={() => { warnPaid(tender); clear(); focusSearch(); }}>Clear bill</Button>}
        {lines.length === 0 && saved === null && <p className="text-center text-[12px] text-ink-3"><Kbd>F2</Kbd> search</p>}
      </section>

      {safetyOpen && (
        <SafetyDialog
          warnings={warnings}
          mayConfirm={Boolean(options.confirmSafety)}
          action={safetyOpen === "save" ? "Confirm and save the bill" : "Confirm"}
          onClose={() => setSafetyOpen(null)}
          onClosed={() => { if (safetyOpen !== "save") focusSearch(); }}
          onConfirm={(read) => {
            const then = safetyOpen;
            setConfirmed(read);
            setSafetyOpen(null);
            if (then === "save") void save(read).catch(() => toast.error("Couldn't save the bill."));
          }}
        />
      )}
      {saved && <ReceiptDialog bill={saved} printer={options.bluetoothPrinter} onClose={() => { setSaved(null); setTimeout(focusSearch); }} />}
    </div>
  );
}
