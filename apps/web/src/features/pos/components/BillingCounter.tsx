"use client";

import { useEffect, useRef, useState } from "react";
import { useSearchParams } from "next/navigation";
import { useQueryClient } from "@tanstack/react-query";
import type { PosItem, PosOptions } from "@meno/api-client";
import type { PosLineColumn } from "@meno/validation";
import { isApiError } from "@meno/api-client";
import { Button, Callout, Input, Kbd } from "@meno/ui";
import { toast } from "sonner";
import { pointsUsed } from "@/features/crm/benefits";
import { PosBenefits, type AppliedBenefit } from "@/features/crm/components/PosBenefits";
import { customerName } from "@/features/sales/heldUtils";
import { PRINT_PERMISSION } from "@/features/sales/printUtils";
import { usePermissions } from "@/hooks/usePermissions";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { billBody, canSellLoose, holdRequest, recallNotes, repeatLine, validPct, type CartLine } from "../cart";
import { useAskDiscountApproval, useBranchHeldBills, useHoldBill, useLastBill, useLastRates, usePosQuote, usePostBill } from "../queries";
import { keepBillForLater } from "../offlineQueue";
import { tenderPayments, type Payment, type Tender } from "../payment";
import { NO_WALK_IN, walkInBody, type WalkInDetails } from "../walkIn";
import { BillSavedDialog, type SavedBill } from "./BillSavedDialog";
import { NewCustomerDialog } from "./NewCustomerDialog";
import { PaymentDialog } from "./PaymentDialog";
import { PosCustomerCard, WALK_IN, type BillCustomer } from "./PosCustomerCard";
import { PosInfoStrip } from "./PosInfoStrip";
import { PosKeyHints } from "./PosKeyHints";
import { PosLineGrid, type PosLineGridHandle } from "./PosLineGrid";
import { PosPayment, type PosPaymentHandle } from "./PosPayment";
import { PosPrescriptionCard } from "./PosPrescriptionCard";
import { PosSearch } from "./PosSearch";
import { PosTotals } from "./PosTotals";
import { RecallDialog } from "./RecallDialog";
import { SubstitutesDialog } from "./SubstitutesDialog";

type Layer = "customer" | "prescription" | "new-customer" | "split" | "recall" | null;

/**
 * The bill being made (docs/design/mockups/dashboard-demo.html, POS): the lines on the left, the customer, prescription, totals
 * and payment on the right. The server prices every change; F10 posts the bill once (its own Idempotency-Key).
 */
export function BillingCounter({ branchId, options, columns, counter }: { branchId: string | undefined; options: PosOptions; columns: PosLineColumn[]; counter: React.ReactNode }) {
  const search = useRef<HTMLInputElement>(null);
  const billDiscount = useRef<HTMLInputElement>(null);
  const grid = useRef<PosLineGridHandle>(null);
  const payment = useRef<PosPaymentHandle>(null);
  const params = useSearchParams();
  const permissions = usePermissions();
  const tenders = options.tenders ?? [];
  const blankTender: Tender = { code: tenders[0]?.code ?? "", received: "", reference: "" };

  const [lines, setLines] = useState<CartLine[]>([]);
  const [current, setCurrent] = useState("");
  const [discount, setDiscount] = useState("");
  const [customer, setCustomer] = useState<BillCustomer>(WALK_IN);
  // A member discount or points put on this bill (CRM-08, PTY-08); any change to the bill takes the points off again.
  const [benefit, setBenefit] = useState<AppliedBenefit | null>(null);
  // A prescription picked here (F4) or on the prescription screen (POS-06): the server checks it covers what is billed.
  const [prescriptionId, setPrescriptionId] = useState(params.get("prescription") ?? "");
  const [walkIn, setWalkIn] = useState<WalkInDetails>(NO_WALK_IN);
  const [tender, setTender] = useState<Tender>(blankTender);
  const [layer, setLayer] = useState<Layer>(params.has("recall") ? "recall" : null);
  const [typedCustomer, setTypedCustomer] = useState("");
  const [notes, setNotes] = useState<string[]>([]);
  const [saved, setSaved] = useState<SavedBill | null>(null);
  const key = useIdempotencyKey();
  const holdKey = useIdempotencyKey();
  const post = usePostBill();
  const queryClient = useQueryClient();
  const hold = useHoldBill();

  // POS-16: the out-of-stock medicine whose substitutes are being looked at.
  const [wanted, setWanted] = useState<PosItem | null>(null);
  const lastBill = useLastBill();
  const rates = useLastRates(customer.id, [...new Set(lines.map((l) => l.item.id ?? ""))].sort());
  const lastRates = customer.id ? new Map((rates.data?.items ?? []).map((r) => [r.itemId ?? "", r])) : undefined;

  const canHold = permissions.has("sales.held.manage");
  const canRecall = canHold && permissions.has("sales.held.view");
  const held = useBranchHeldBills(branchId, canRecall);
  const heldCount = held.data?.summary?.openCount ?? 0;

  const priceable = billBody(branchId, lines, discount, customer.id, customer.name);
  const details = customer.id ? undefined : walkInBody(walkIn);
  const body = priceable && details !== null ? { ...priceable, prescriptionId: prescriptionId || undefined, walkIn: details } : null;
  const debounced = useDebouncedValue(JSON.stringify(body), 150);
  const quoteBody = debounced === JSON.stringify(body) ? body : null;
  // The bill's own id once a manager was asked about its discount (POS-21); any edit starts a new bill, so the ask is forgotten.
  const [asked, setAsked] = useState<{ key: string; percent: string } | null>(null);
  const ask = useAskDiscountApproval();
  const quote = usePosQuote(quoteBody, asked?.key);
  const fresh = body !== null && quoteBody !== null && quote.data && !quote.isFetching && !quote.isError;
  const total = fresh ? quote.data?.totals?.grandTotal : undefined;
  const tendered = tenderPayments(tender, total ?? "0", Boolean(customer.id));
  const canSave = total !== undefined && "payments" in tendered && !post.isPending;

  const focusSearch = () => search.current?.focus();
  /** Any change to the bill is a new bill to the server: a new key, and no earlier error or approval. */
  const edited = () => {
    setAsked(null);
    key.reset();
    holdKey.reset();
    post.reset();
  };
  const dropPoints = () => {
    if (!benefit?.points) return;
    setDiscount(benefit.memberPct);
    setBenefit(null);
  };
  const change = (next: CartLine[]) => {
    dropPoints();
    setLines(next);
    edited();
  };
  const update = (lineKey: string, patch: Partial<CartLine>) => change(lines.map((l) => (l.key === lineKey ? { ...l, ...patch } : l)));
  const remove = (lineKey: string) => {
    change(lines.filter((l) => l.key !== lineKey));
    focusSearch();
  };
  const step = (lineKey: string, by: 1 | -1) => {
    const line = lines.find((l) => l.key === lineKey);
    if (line && /^\d+$/.test(line.qty)) update(line.key, { qty: String(Math.max(1, Number(line.qty) + by)) });
  };
  const chooseCustomer = (next: BillCustomer) => {
    if (benefit) {
      setDiscount("");
      setBenefit(null);
    }
    setCustomer(next);
    edited();
  };
  const choosePrescription = (id: string) => {
    setPrescriptionId(id);
    edited();
  };
  const clear = () => {
    change([]);
    setCurrent("");
    setDiscount("");
    setBenefit(null);
    setCustomer(WALK_IN);
    setPrescriptionId("");
    setTender(blankTender);
    setNotes([]);
    setWalkIn(NO_WALK_IN);
  };

  const save = async (payments: Payment[]) => {
    if (!body || post.isPending) return;
    const request = { ...body, payments, branchId: body.branchId ?? branchId };
    const billKey = key.get();
    try {
      const bill = await post.mutateAsync({ body: request, key: billKey });
      setSaved({ bill, customer: customerName(customer.name), lineCount: lines.length });
      if (benefit?.points && customer.id && total) void redeemPoints(benefit.points, customer.id, total);
      clear();
      setLayer(null);
    } catch (error) {
      if (!(await keepBillForLater(error, request, billKey))) return; // shown from post.error
      clear();
      setLayer(null);
      toast.success("Saved on this computer. It will be sent and numbered when the connection returns.");
      if (benefit?.points) toast.warning("Take the used points off on the loyalty transactions page once you are online.");
      focusSearch();
    }
  };
  /** After the bill is saved; a failure never undoes the bill. */
  const redeemPoints = async (used: NonNullable<AppliedBenefit["points"]>, partyId: string, after: string) => {
    const points = pointsUsed(used.offered, used.minimum, used.value, used.before, after);
    if (points === 0) return;
    try {
      await api.post("/api/v1/crm/loyalty-entries", { body: { id: used.id, partyId, type: "REDEEM", points } });
      await queryClient.invalidateQueries({ queryKey: ["crm"] });
    } catch (error) {
      toast.error(problemMessage(error, `The bill is saved but ${points} points weren't taken off. Do it on the loyalty transactions page.`));
    }
  };
  const saveNow = () => {
    if (lines.length === 0) toast.info("Add a medicine first.");
    else if (canSave) void save(tendered.payments);
  };

  const holdNow = async () => {
    if (!canHold || hold.isPending) return;
    if (lines.length === 0) return void toast.info("There is nothing to hold yet.");
    // A held bill has no place for these two, so its notes tell whoever recalls it.
    const lost = [discount && discount !== "0" ? `Bill discount was ${discount}%.` : "", prescriptionId ? "A prescription was added: add it again." : ""].filter(Boolean).join(" ");
    const request = validPct(discount) ? holdRequest(branchId, lines, customer, lost) : null;
    if (!request) return void toast.error("Fix the highlighted quantity or discount before holding this bill.");
    try {
      await hold.mutateAsync({ body: request, key: holdKey.get() });
      clear();
      toast.success("Bill held. Press F7 to recall it.");
      focusSearch();
    } catch (error) {
      toast.error(problemMessage(error, "Couldn't hold the bill. Try again."));
    }
  };
  const recallNow = () => {
    if (!canRecall) return;
    if (lines.length > 0) toast.info("Hold or finish this bill before recalling another.");
    else setLayer("recall");
  };
  const newCustomer = (typed: string) => {
    if (!permissions.has("party.customer.create")) return;
    setTypedCustomer(typed);
    setLayer("new-customer");
  };

  /** POS-17: bill the customer's last medicines again, on today's batches and prices. */
  const repeatLast = async () => {
    if (!customer.id) return void toast.info("Choose the customer first (F3).");
    if (lines.length > 0) return void toast.info("Hold or finish this bill before repeating the last one.");
    if (lastBill.isPending) return;
    try {
      const last = await lastBill.mutateAsync({ partyId: customer.id, branchId });
      const all = last.lines ?? [];
      if (all.length === 0) return void toast.info("This customer has no earlier bill.");
      const next = all.flatMap((l) => repeatLine(l, Boolean(options.looseSale)) ?? []);
      const missing = all.filter((l) => !l.item?.batches?.length).map((l) => l.itemName ?? "");
      change(next);
      setCurrent(next[0]?.key ?? "");
      setNotes([`Repeated from bill ${last.docNo}. Check the quantities.`, ...(missing.length ? [`No stock now: ${missing.join(", ")}.`] : [])]);
    } catch (error) {
      toast.error(problemMessage(error, "Couldn't load the last bill."));
    }
  };
  const addItem = ({ item, batch }: { item: PosItem; batch: CartLine["batch"] }) => {
    const existing = lines.find((l) => l.batch.id === batch.id && !l.loose && /^\d+$/.test(l.qty));
    if (existing) {
      step(existing.key, 1);
      setCurrent(existing.key);
      return;
    }
    const line: CartLine = { key: crypto.randomUUID(), item, batch, qty: "1", loose: false, discountPct: "", fefoReason: "" };
    change([...lines, line]);
    setCurrent(line.key);
  };

  // The counter's keys (docs/design/POS_KEYBOARD.md). An open dialog or list has its own.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (layer || wanted || saved || e.defaultPrevented) return;
      const line = lines.find((l) => l.key === current) ?? lines.at(-1);
      const typing = e.target instanceof HTMLInputElement || e.target instanceof HTMLTextAreaElement;
      if (e.altKey && e.code === "KeyN") newCustomer("");
      else if (e.altKey && e.code === "KeyR") void repeatLast();
      else if (e.key === "F2") {
        focusSearch();
        search.current?.select();
      } else if (e.key === "F3") setLayer("customer");
      else if (e.key === "F4") setLayer("prescription");
      else if (e.key === "F6") {
        if (!e.repeat) void holdNow();
      } else if (e.key === "F7") recallNow();
      else if (e.key === "F8") {
        billDiscount.current?.focus();
        billDiscount.current?.select();
      } else if (e.key === "F9") payment.current?.next();
      else if (e.key === "F10") {
        if (!e.repeat) saveNow();
      } else if (e.ctrlKey && e.key === "Delete" && line) remove(line.key);
      else if (e.ctrlKey && e.key.toLowerCase() === "l" && line && options.looseSale && canSellLoose(line.item)) update(line.key, { loose: !line.loose, qty: "1" });
      else if (!typing && line && (e.key === "+" || e.key === "-")) step(line.key, e.key === "+" ? 1 : -1);
      else return;
      e.preventDefault();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  });

  const aboveLimit = quote.isError && quoteBody && isApiError(quote.error) && quote.error.code === "SALES_POS_DISCOUNT_ABOVE_LIMIT" && permissions.has("approval.discount.request");
  const toggle = (name: Layer) => (open: boolean) => setLayer(open ? name : null);

  return (
    <div data-full-bleed className="grid min-h-0 flex-1 lg:grid-cols-[minmax(0,1fr)_320px] lg:grid-rows-[minmax(0,1fr)] 2xl:grid-cols-[minmax(0,1fr)_360px]" data-testid="pos-billing">
      <div className="flex min-h-0 min-w-0 flex-col bg-raised lg:border-r lg:border-line">
        <PosInfoStrip branchId={branchId} counter={counter} heldCount={heldCount} onRecall={recallNow} />
        <PosSearch
          ref={search}
          branchId={branchId}
          onIntoLines={(by) => grid.current?.focusLine(by === 1 ? 0 : -1)}
          onPickBundle={(bundle) => {
            // A kit adds one line per component (first-expiry batch), so stock comes off the components and each is taxed as itself (CAT-26).
            const added: CartLine[] = (bundle.parts ?? []).flatMap((p) => {
              const batch = p.item?.batches?.[0];
              return batch && p.item ? [{ key: crypto.randomUUID(), item: p.item, batch, qty: p.qty ?? "1", loose: false, discountPct: "", fefoReason: "", bundle: bundle.name }] : [];
            });
            if (added.length === 0) return;
            change([...lines, ...added]);
            setCurrent(added.at(-1)!.key);
          }}
          onPick={addItem}
          onNoStock={setWanted}
        />
        {(notes.length > 0 || (quote.isError && quoteBody)) && (
          <div className="flex flex-col gap-2 border-b border-line px-4 py-2.5 sm:px-5">
            {notes.length > 0 && (
              <Callout tone="info" action={<Button size="sm" variant="ghost" onClick={() => setNotes([])}>Got it</Button>}>
                <span data-testid="pos-recall-notes">{notes.join(" ")}</span>
              </Callout>
            )}
            {quote.isError && quoteBody && <Callout tone="critical">{problemMessage(quote.error, "Couldn't price the bill.")}</Callout>}
            {aboveLimit && (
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
        )}
        <PosLineGrid
          ref={grid}
          lines={lines}
          priced={quote.data?.lines ?? []}
          current={current}
          visibleLineColumns={columns}
          looseAllowed={Boolean(options.looseSale)}
          onChange={update}
          onRemove={remove}
          onFocusLine={setCurrent}
          onStep={step}
          onLeave={focusSearch}
          lastRates={lastRates}
        />
        <PosKeyHints />
      </div>

      <aside aria-label="Bill" className="flex min-h-0 min-w-0 flex-col border-t border-line bg-paper lg:border-t-0">
        <div className="flex min-h-0 flex-1 flex-col overflow-y-auto">
          <PosCustomerCard
            customer={customer}
            onChange={chooseCustomer}
            open={layer === "customer"}
            onOpenChange={toggle("customer")}
            canSearch={permissions.has("party.customer.view")}
            canAdd={permissions.has("party.customer.create")}
            onNew={newCustomer}
            onDone={focusSearch}
            walkIn={walkIn}
            genders={options.genders ?? []}
            onWalkInChange={(next) => {
              setWalkIn(next);
              edited();
            }}
          />
          {customer.id && lines.length === 0 && (
            <div className="border-b border-line px-4 py-2.5 2xl:px-5">
              <Button variant="outline" size="sm" loading={lastBill.isPending} onClick={() => void repeatLast()} data-testid="pos-repeat">Repeat last bill <Kbd>Alt R</Kbd></Button>
            </div>
          )}
          <PosPrescriptionCard
            prescriptionId={prescriptionId}
            onChange={choosePrescription}
            branchId={branchId}
            itemIds={[...new Set(lines.map((l) => l.item.id ?? ""))]}
            open={layer === "prescription"}
            onOpenChange={toggle("prescription")}
            onDone={focusSearch}
          />
          <div className="flex flex-col gap-1.5 border-b border-line px-4 py-2.5 2xl:px-5">
            <div className="flex items-center gap-2 text-[13px] text-ink-3">
              <label htmlFor="pos-bill-discount">Bill discount %</label>
              <Kbd>F8</Kbd>
              <Input
                ref={billDiscount}
                id="pos-bill-discount"
                inputMode="decimal"
                placeholder="0"
                className="ml-auto h-8 w-20 px-2 text-right tabular-nums"
                aria-invalid={!validPct(discount)}
                value={discount}
                onChange={(e) => { setDiscount(e.target.value.trim()); setBenefit(null); edited(); }}
                onKeyDown={(e) => { if (e.key === "Enter") focusSearch(); }}
                data-testid="pos-bill-discount"
              />
            </div>
            <PosBenefits
              partyId={customer.id}
              discount={discount}
              total={total}
              applied={benefit}
              onApply={(next) => {
                setBenefit(next);
                setDiscount(next.pct);
                edited();
              }}
            />
            {!validPct(discount) && <p role="alert" className="text-[12px] text-critical">Enter 0 to 100, up to 2 decimals.</p>}
            <PosTotals totals={lines.length > 0 ? quote.data?.totals : undefined} lineCount={lines.length} />
          </div>
          <PosPayment
            ref={payment}
            tenders={tenders}
            upiId={options.upiId}
            tender={tender}
            onChange={setTender}
            total={total}
            hasCustomer={Boolean(customer.id)}
            onSplit={() => setLayer("split")}
            splitDisabled={total === undefined}
            onSave={saveNow}
          />
        </div>
        <div className="sticky bottom-0 flex flex-col gap-2 border-t border-line bg-paper px-4 py-3 lg:static 2xl:px-5">
          {post.isError && layer !== "split" && <Callout tone="critical"><span data-testid="pos-save-error">{problemMessage(post.error, "Couldn't save the bill. Try again.")}</span></Callout>}
          <div className="grid grid-cols-[1fr_2fr] gap-2">
            <Button variant="outline" className="h-[42px] text-[14px]" onClick={() => void holdNow()} disabled={!canHold || lines.length === 0} loading={hold.isPending} data-testid="pos-hold">Hold <Kbd>F6</Kbd></Button>
            <Button className="h-[42px] text-[14.5px]" onClick={saveNow} disabled={!canSave} loading={post.isPending && layer !== "split"} data-testid="pos-pay">Save &amp; print <Kbd className="text-paper">F10</Kbd></Button>
          </div>
          {lines.length > 0 && <Button variant="link" className="self-center text-[12px]" onClick={() => { clear(); focusSearch(); }} data-testid="pos-clear">Clear bill</Button>}
        </div>
      </aside>

      {wanted && (
        <SubstitutesDialog
          branchId={branchId}
          item={wanted}
          onClose={() => setWanted(null)}
          onClosed={focusSearch}
          onPick={(choice) => {
            addItem(choice);
            setWanted(null);
          }}
        />
      )}
      {layer === "split" && (
        <PaymentDialog
          open
          onOpenChange={toggle("split")}
          onClosed={focusSearch}
          total={total ?? quote.data?.totals?.grandTotal ?? "0"}
          tenders={tenders}
          hasCustomer={Boolean(customer.id)}
          pending={post.isPending}
          error={post.isError ? problemMessage(post.error, "Couldn't save the bill. Try again.") : null}
          onSave={(payments) => void save(payments)}
        />
      )}
      {layer === "recall" && canRecall && (
        <RecallDialog
          branchId={branchId}
          looseSale={Boolean(options.looseSale)}
          onClose={() => setLayer(null)}
          onClosed={focusSearch}
          onRecalled={(bill, recalled) => {
            clear();
            setLines(recalled);
            setCurrent(recalled[0]?.key ?? "");
            setCustomer({ id: bill.partyId ?? "", name: bill.customerName ?? "" });
            setNotes(recallNotes(bill, recalled));
            setLayer(null);
          }}
        />
      )}
      {layer === "new-customer" && (
        <NewCustomerDialog
          typed={typedCustomer}
          onClose={() => setLayer(null)}
          onClosed={focusSearch}
          onSaved={(next) => {
            chooseCustomer(next);
            setLayer(null);
          }}
        />
      )}
      {saved && <BillSavedDialog saved={saved} canPrint={permissions.has(PRINT_PERMISSION)} onClose={() => setSaved(null)} onClosed={focusSearch} />}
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
