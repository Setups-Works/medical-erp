"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { useQueryClient } from "@tanstack/react-query";
import type { PosItem, PosOptions, PosQuote } from "@marunthagam/api-client";
import type { PosLineColumn } from "@marunthagam/validation";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, Input, Kbd, Select, formatInstantInZone, formatMoney } from "@marunthagam/ui";
import { toast } from "sonner";
import { pointsUsed } from "@/features/crm/benefits";
import { PosBenefits, type AppliedBenefit } from "@/features/crm/components/PosBenefits";
import { PosOffers } from "./PosOffers";
import { customerName } from "@/features/sales/heldUtils";
import { PRINT_PERMISSION } from "@/features/sales/printUtils";
import { usePermissions } from "@/hooks/usePermissions";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { NEW_SALES_RETURN_HREF, SALES_RETURN_MANAGE_PERMISSION } from "@/features/returns/salesReturnUtils";
import { applyConversions, billBody, canSellLoose, holdRequest, recallNotes, repeatLine, validPct, type BillService, type CartLine } from "../cart";
import { useAskDiscountApproval, useBranchHeldBills, useHoldBill, useLastBill, useLastRates, usePosQuote, usePosSafety, usePostBill, useShareBill } from "../queries";
import { keepBillForLater, keepOfflineBill } from "../offlineQueue";
import { creditProblem, customerInCopy, offlineTenders, searchCustomers } from "../offline/customers";
import { offlineQuote, offlineWarnings, searchOffline } from "../offline/engine";
import { canHoldHere, heldCart, holdHere, takeHeld } from "../offline/held";
import { useOfflineState } from "@/features/offline/store";
import type { LocalHeld } from "@/features/offline/types";
import { OfflineReturnDialog } from "./OfflineReturnDialog";
import type { OfflineCounter } from "../offline/useOfflineCounter";
import { ProvisionalSlipDialog, type ProvisionalSlip } from "./ProvisionalSlipDialog";
import { VOUCHER, machinesAt, paise, rupees, tenderPayments, type Payment, type Tender } from "../payment";
import { NO_WALK_IN, walkInBody, type WalkInDetails } from "../walkIn";
import { BillSavedDialog, type SavedBill } from "./BillSavedDialog";
import { useTabInFront, useTabReport } from "@/features/workTabs/scope";
import { usePractising } from "@/stores/practice";
import { warnPaid } from "../warnPaid";
import { afterBill, usePoleDisplay } from "../hardware";
import { BillServices } from "./BillServices";
import { ConversionDialog } from "./ConversionDialog";
import { EditCustomerDialog } from "./EditCustomerDialog";
import { ItemInfoDialog } from "./ItemInfoDialog";
import { NewCustomerDialog, type CustomerSeed } from "./NewCustomerDialog";
import { PaymentDialog } from "./PaymentDialog";
import { PosCustomerCard, WALK_IN, type BillCustomer } from "./PosCustomerCard";
import { PosInfoStrip } from "./PosInfoStrip";
import { PosKeyHints } from "./PosKeyHints";
import { PosLineGrid, type PosLineGridHandle } from "./PosLineGrid";
import { PosPayment, type PosPaymentHandle } from "./PosPayment";
import { PosPrescriptionCard, type BillDoctor } from "./PosPrescriptionCard";
import { PosSearch } from "./PosSearch";
import { PosTotals } from "./PosTotals";
import { RecallDialog } from "./RecallDialog";
import { RepeatWalkInsDialog } from "./RepeatWalkInsDialog";
import { ExchangeCredit, type ExchangeUse } from "./ExchangeCredit";
import { VoucherReminder } from "./VoucherReminder";
import { SafetyDialog } from "./SafetyDialog";
import { ServicesDialog } from "./ServicesDialog";
import { ShortcutsDialog } from "./ShortcutsDialog";
import { SubstitutesDialog } from "./SubstitutesDialog";
import { UnknownBarcodeDialog } from "./UnknownBarcodeDialog";

/** The API keeps up to 200 characters of notes on a held bill. */
const HELD_NOTES_MAX = 200;

type Layer = "customer" | "prescription" | "new-customer" | "edit-customer" | "repeat-walk-ins" | "split" | "recall" | "return" | "services" | "convert" | "safety" | "help" | null;

/**
 * The bill being made (docs/design/mockups/dashboard-demo.html, POS): the lines on the left, the customer, prescription, totals
 * and payment on the right. The server prices every change; F10 posts the bill once (its own Idempotency-Key).
 */
const NO_PHARMACIST = "NONE";

export function BillingCounter({ branchId, options, columns, counter, hasCashDrawer = false, offline = null }: { branchId: string | undefined; options: PosOptions; columns: PosLineColumn[]; counter: React.ReactNode; hasCashDrawer?: boolean; offline?: OfflineCounter | null }) {
  // Cut off, the bill is priced from this computer's copy; the copy must be of this counter's branch.
  const local = offline && (!branchId || offline.catalogue.branchId === branchId) ? offline : null;
  const search = useRef<HTMLInputElement>(null);
  const billDiscount = useRef<HTMLInputElement>(null);
  const grid = useRef<PosLineGridHandle>(null);
  const payment = useRef<PosPaymentHandle>(null);
  const params = useSearchParams();
  const router = useRouter();
  const permissions = usePermissions();
  const tenders = (local ? offlineTenders(local.catalogue) : options.tenders) ?? [];
  const machines = local ? [] : machinesAt(options, branchId);
  const blankTender: Tender = { code: tenders[0]?.code ?? "", received: "", reference: "" };

  const [lines, setLines] = useState<CartLine[]>([]);
  const [current, setCurrent] = useState("");
  const [discount, setDiscount] = useState("");
  /** PRC-15: the coupon code on this bill, in capitals. */
  const [coupon, setCoupon] = useState("");
  const [customer, setCustomer] = useState<BillCustomer>(WALK_IN);
  // A member discount or points put on this bill (CRM-08, PTY-08); any change to the bill takes the points off again.
  const [benefit, setBenefit] = useState<AppliedBenefit | null>(null);
  // A prescription picked here (F4) or on the prescription screen (POS-06): the server checks it covers what is billed.
  const [prescriptionId, setPrescriptionId] = useState(params.get("prescription") ?? "");
  const [walkIn, setWalkIn] = useState<WalkInDetails>(NO_WALK_IN);
  const [chosenTender, setTender] = useState<Tender>(blankTender);
  // Gift vouchers aren't offered offline: a choice made before the connection dropped falls back.
  const tender = tenders.some((t) => t.code === chosenTender.code) ? chosenTender : blankTender;
  const [billNo, setBillNo] = useState(0);
  const practising = usePractising();
  const inFront = useTabInFront();
  const [slip, setSlip] = useState<ProvisionalSlip | null>(null);
  const keeping = useRef(false);
  const [layer, setLayer] = useState<Layer>(params.has("recall") ? "recall" : null);
  const [seed, setSeed] = useState<CustomerSeed>({});
  const [services, setServices] = useState<BillService[]>([]);
  const [doctor, setDoctor] = useState<BillDoctor | null>(null);
  // Who dispenses: the signed-in pharmacist, or the one chosen here; it stays for the next bills at this counter.
  const pharmacists = (options.pharmacists ?? []).filter((p) => !p.branchId || p.branchId === branchId);
  const [chosenPharmacist, setChosenPharmacist] = useState<string | null>(null);
  const pharmacistId = pharmacists.find((p) => p.id === (chosenPharmacist ?? options.myPharmacistId))?.id ?? "";
  // CMP-13: the keys of the safety warnings read and confirmed on this bill.
  const [confirmed, setConfirmed] = useState<string[]>([]);
  // The payments of the split dialog, waiting for a safety confirmation.
  /** POS-12: the credit put on this bill when it doesn't pay all of it; the rest is taken in the split dialog. */
  const [exchange, setExchange] = useState<ExchangeUse | null>(null);
  const exchangeReturn = params.get("exchange");
  const [waiting, setWaiting] = useState<Payment[] | null>(null);
  const [info, setInfo] = useState<PosItem | null>(null);
  const [unknownCode, setUnknownCode] = useState("");
  const [notes, setNotes] = useState<string[]>([]);
  const [saved, setSaved] = useState<SavedBill | null>(null);
  const key = useIdempotencyKey();
  const holdKey = useIdempotencyKey();
  const post = usePostBill();
  const share = useShareBill();
  const queryClient = useQueryClient();
  const hold = useHoldBill();
  useTabReport({
    name: customer.name,
    dirty: lines.length > 0 || services.length > 0 || Boolean(customer.id || customer.name || tender.paid || prescriptionId) || post.isPending,
    warning: tender.paid ? `${formatMoney(tender.paid)} was paid online (${tender.reference}) and is on no bill yet.` : undefined,
  });

  // POS-16, POS-24: the medicine whose same-salt alternatives are being looked at, and the line it would replace.
  const [wanted, setWanted] = useState<{ item: PosItem; lineKey?: string } | null>(null);
  const lastBill = useLastBill();
  const rates = useLastRates(local ? "" : customer.id, [...new Set(lines.map((l) => l.item.id ?? ""))].sort());
  const lastRates = customer.id && !local ? new Map((rates.data?.items ?? []).map((r) => [r.itemId ?? "", r])) : undefined;

  // POS-15: cut off, a bill is held on this computer and goes to the branch's held bills later.
  const canHold = permissions.has("sales.held.manage") && (!local || canHoldHere());
  const canRecall = canHold && permissions.has("sales.held.view");
  const held = useBranchHeldBills(branchId, canRecall && !local);
  const copy = useOfflineState();
  const heldHere = copy.catalogue ? copy.held.filter((h) => h.request.branchId === (branchId ?? copy.catalogue?.branchId)) : [];
  const heldCount = (local ? 0 : (held.data?.summary?.openCount ?? 0)) + heldHere.length;
  /** The bill that saving was last tried with online: the server may have it, so it gets no number of this computer's own. */
  const triedKey = useRef("");
  const offlineCustomers = Boolean(local?.catalogue.extras?.customers);

  const priceable = billBody(branchId, lines, discount, customer.id, customer.name, services);
  const details = customer.id ? undefined : walkInBody(walkIn);
  const body = priceable && details !== null ? { ...priceable, prescriptionId: prescriptionId || undefined, doctorId: prescriptionId ? undefined : doctor?.id, walkIn: details, couponCode: coupon || undefined, pharmacistId: (!local && pharmacistId) || undefined } : null;
  const debounced = useDebouncedValue(JSON.stringify(body), 150);
  const quoteBody = debounced === JSON.stringify(body) ? body : null;
  // The bill's own id once a manager was asked about its discount (POS-21); any edit starts a new bill, so the ask is forgotten.
  const [asked, setAsked] = useState<{ key: string; percent: string } | null>(null);
  const ask = useAskDiscountApproval();
  const quote = usePosQuote(local ? null : quoteBody, asked?.key);
  const localQuote = local && body && lines.length + services.length > 0 ? offlineQuote(local.catalogue, local.taken, { ...body, branchId: body.branchId ?? branchId }, new Date()) : null;
  const priced = local ? (localQuote?.ok ? localQuote.quote : undefined) : quote.data;
  const quoteProblem = local
    ? (localQuote && !localQuote.ok ? localQuote.message : null)
    : quote.isError && quoteBody ? problemMessage(quote.error, "Couldn't price the bill.") : null;
  const fresh = local ? priced !== undefined : body !== null && quoteBody !== null && quote.data && !quote.isFetching && !quote.isError;
  const total = fresh ? priced?.totals?.grandTotal : undefined;
  usePoleDisplay((lines.find((l) => l.key === current) ?? lines.at(-1))?.item.name, total, inFront);
  const tendered = tenderPayments(tender, total ?? "0", Boolean(customer.id));
  const canSave = total !== undefined && "payments" in tendered && !post.isPending;

  const itemIds = [...new Set(lines.map((l) => l.item.id ?? ""))].sort();
  const safety = usePosSafety(customer.id, itemIds, !local && options.safetyMode !== "OFF");
  const warnings = itemIds.length === 0 ? [] : local ? offlineWarnings(local.catalogue, itemIds) : (safety.data?.warnings ?? []);
  const unread = warnings.filter((w) => !confirmed.includes(w.key ?? ""));
  const nameNeeded = post.isError && isApiError(post.error) && post.error.code === "SALES_POS_PATIENT_NAME_REQUIRED";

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
    setConfirmed([]);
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
    setCoupon("");
    setBenefit(null);
    setCustomer(WALK_IN);
    setPrescriptionId("");
    setTender(blankTender);
    setBillNo((n) => n + 1);
    setNotes([]);
    setWalkIn(NO_WALK_IN);
    setServices([]);
    setDoctor(null);
    setConfirmed([]);
    setWaiting(null);
    setExchange(null);
  };

  const save = async (payments: Payment[], read = confirmed) => {
    if (!body || post.isPending) return;
    if (warnings.some((w) => !read.includes(w.key ?? ""))) {
      setWaiting(payments);
      return setLayer("safety");
    }
    const request = { ...body, payments, safetyConfirmed: read.length > 0 ? read : undefined, branchId: body.branchId ?? branchId };
    const billKey = key.get();
    if (local) {
      // Nothing is sent: the bill, already checked by the offline quote, is signed and kept until the server answers.
      if (!localQuote?.ok || !total || keeping.current) return;
      const over = creditProblem(local.catalogue, local.waiting.map((w) => w.payload), request);
      if (over) return void toast.error(over);
      keeping.current = true;
      try {
        const done = await keepOfflineBill(request, billKey, total, localQuote.quote, triedKey.current === billKey);
        if (done) kept(billKey, payments, localQuote.quote, done.docNo);
      } finally {
        keeping.current = false;
      }
      return;
    }
    try {
      triedKey.current = billKey;
      const bill = await post.mutateAsync({ body: request, key: billKey });
      setSaved({ bill, customer: customerName(customer.name), lineCount: lines.length + services.length });
      afterBill(hasCashDrawer, payments, bill.changeDue);
      // Not awaited: the counter moves on, and a failed message never undoes the bill.
      if (customer.id && bill.id && permissions.has(PRINT_PERMISSION)) share.mutate(bill.id);
      else share.reset();
      if (benefit?.points && customer.id && total) void redeemPoints(benefit.points, customer.id, total);
      clear();
      setLayer(null);
    } catch (error) {
      if (isApiError(error) && error.code === "SALES_POS_SAFETY_UNCONFIRMED") {
        // The server found a warning this screen had not loaded yet: load it, so it can be read and confirmed.
        const latest = await safety.refetch();
        if (latest.data?.warnings?.length) {
          setConfirmed([]);
          setWaiting(payments);
          return setLayer("safety");
        }
      }
      if (!(await keepBillForLater(error, request, billKey, total, priced))) return; // shown from post.error
      if (priced) kept(billKey, payments, priced, null);
      if (benefit?.points) toast.warning("Take the used points off on the loyalty transactions page once you are online.");
    }
  };
  /** A bill kept on this computer: the drawer, a provisional slip and a clean counter. */
  const kept = (billKey: string, payments: Payment[], quoted: PosQuote, docNo: string | null) => {
    const change = "payments" in tendered ? tendered.change : "0.00";
    setSlip({
      shop: options.branches?.find((b) => b.code === branchId)?.label ?? "",
      reference: billKey,
      docNo,
      at: formatInstantInZone(new Date().toISOString(), "Asia/Kolkata"),
      customer: customerName(customer.name),
      quote: quoted,
      change,
    });
    afterBill(hasCashDrawer, payments, change);
    clear();
    setLayer(null);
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
  const applyExchange = (credit: ExchangeUse) => {
    if (total === undefined) return;
    if (paise(credit.balance) >= paise(total)) return setTender({ code: VOUCHER, received: "", reference: credit.code });
    setExchange(credit);
    setLayer("split");
  };
  const saveNow = () => {
    if (lines.length === 0 && services.length === 0) toast.info("Add a medicine or a service first.");
    else if (canSave && !payment.current?.askOnline()) void save(tendered.payments);
  };
  const paidOnline = (next: Tender) => {
    setTender(next);
    // Kept on the bill whatever happens next, so a refused save never loses the payment id.
    const done = total === undefined ? null : tenderPayments(next, total, Boolean(customer.id));
    if (done && "payments" in done) void save(done.payments);
  };

  const holdNow = async () => {
    if (!canHold || hold.isPending) return;
    if (lines.length === 0) return void toast.info("There is nothing to hold yet.");
    if (tender.paid) return void toast.error("This bill is already paid online. Save it instead of holding it.");
    // A held bill has no place for these, so its notes tell whoever recalls it.
    const lost = [coupon ? `Coupon was ${coupon}.` : "", discount && discount !== "0" ? `Bill discount was ${discount}%.` : "", prescriptionId ? "A prescription was added: add it again." : "", doctor && !prescriptionId ? `Doctor was ${doctor.name}.` : "", services.length > 0 ? `Services were ${services.map((s) => `${s.name} (${s.qty})`).join(", ")}.` : ""].filter(Boolean).join(" ");
    const request = validPct(discount) ? holdRequest(branchId, lines, customer, lost.slice(0, HELD_NOTES_MAX)) : null;
    if (!request) return void toast.error("Fix the highlighted quantity or discount before holding this bill.");
    if (local) {
      if (!(await holdHere(holdKey.get(), { ...request, branchId: request.branchId ?? local.catalogue.branchId }, customer))) return void toast.error("This bill couldn't be held on this computer.");
      clear();
      toast.success("Bill held on this computer. Press F7 to recall it.");
      return focusSearch();
    }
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
  /** A bill held on this computer, on the stock and prices of its copy. */
  const recallHere = async (h: LocalHeld) => {
    if (!copy.catalogue) return;
    const found = heldCart(h, copy.catalogue, local?.taken ?? new Map(), new Date());
    if (found.lines.length === 0) return void toast.error("None of these medicines is in stock here now. The bill is still on hold.");
    if (!(await takeHeld(h.key))) return void toast.info("This bill has gone to the branch's held bills. Recall it from there.");
    clear();
    setLines(found.lines);
    setCurrent(found.lines[0]?.key ?? "");
    setCustomer(h.customer);
    setNotes([...recallNotes({ lines: h.request.lines, notes: h.request.notes }, found.lines), ...(found.missing.length ? [`Not in stock here now: ${found.missing.join(", ")}.`] : [])]);
    setLayer(null);
  };
  /** `typed`: a mobile or a name from the search box; what was typed about the walk-in goes along (POS-31). */
  const newCustomer = (typed: string, more: CustomerSeed = {}) => {
    if (local) return void needsConnection("A customer record");
    if (!permissions.has("party.customer.create")) return;
    const mobile = /^\d+$/.test(typed) ? typed : walkIn.mobile;
    const name = typed && mobile !== typed ? typed : customer.id ? "" : customer.name;
    setSeed({ mobile, name, ...(customer.id ? {} : { address: walkIn.address, age: walkIn.age, gender: walkIn.gender }), ...more });
    setLayer("new-customer");
  };
  const needsConnection = (what: string) => toast.info(`${what} needs the connection.`);
  const salesReturn = () => {
    if (!permissions.has(SALES_RETURN_MANAGE_PERMISSION)) return void toast.info("You don't have permission to take sales returns.");
    if (local && !local.catalogue.extras?.returns) return void needsConnection("A sales return");
    if (lines.length > 0 || services.length > 0) return void toast.info("Hold or finish this bill before taking a return.");
    if (local) return setLayer("return");
    router.push(NEW_SALES_RETURN_HREF);
  };
  const openConversions = () => {
    if (!options.convert) return;
    if (local) return void needsConnection("Lower-price equivalents");
    if (lines.length === 0) return void toast.info("Add a medicine first.");
    if (priceable === null) return void toast.info("Fix the highlighted quantity or discount first.");
    setLayer("convert");
  };

  /** POS-17: bill the customer's last medicines again, on today's batches and prices. */
  const repeatLast = async () => {
    if (local) return void needsConnection("Repeating a bill");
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
      if (!inFront || layer || wanted || saved || slip || info || unknownCode || e.defaultPrevented) return;
      const line = lines.find((l) => l.key === current) ?? lines.at(-1);
      const typing = e.target instanceof HTMLInputElement || e.target instanceof HTMLTextAreaElement;
      const empty = !typing || (e.target as HTMLInputElement).value === "";
      // These all ask the server something.
      if (local && (["F1", "F4", ...(offlineCustomers ? [] : ["F3"]), ...(canHoldHere() ? [] : ["F6", "F7"])].includes(e.key) || (e.altKey && ["KeyS", "KeyV"].includes(e.code)))) needsConnection(e.altKey ? "That" : e.key);
      else if (e.key === "?" && empty) setLayer("help");
      else if (e.key === "F1") {
        if (line) setInfo(line.item);
      } else if (e.key === "F12") salesReturn();
      else if (e.altKey && e.code === "KeyS" && line) setWanted({ item: line.item, lineKey: line.key });
      else if (e.altKey && e.code === "KeyG") openConversions();
      else if (e.altKey && e.code === "KeyV") setLayer("services");
      else if (e.altKey && e.code === "KeyN") newCustomer("");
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

  const aboveLimit = !local && quote.isError && quoteBody && isApiError(quote.error) && quote.error.code === "SALES_POS_DISCOUNT_ABOVE_LIMIT" && permissions.has("approval.discount.request");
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
          local={local ? (q) => searchOffline(local.catalogue, local.taken, q, new Date()) : undefined}
          onPick={addItem}
          onNoStock={(item) => (item.blockedReason ? toast.error(item.blockedReason) : local ? toast.info(`${item.name} has no stock left on this computer.`) : setWanted({ item }))}
          onUnknownBarcode={(code) => (local ? toast.info(`No medicine in the offline copy has the barcode ${code}.`) : setUnknownCode(code))}
          onInfo={(item) => (local ? needsConnection("Medicine information") : setInfo(item))}
        />
        {local && (
          <div className="border-b border-line px-4 py-2.5 sm:px-5">
            <Callout tone="warning">
              <span data-testid="pos-offline-note">Offline. Stock and prices are from this computer&rsquo;s copy. Prescriptions, schedule registers, offers, vouchers and services need the connection{offlineCustomers ? "" : ", and so do saved customers and credit"}.</span>
            </Callout>
          </div>
        )}
        {(notes.length > 0 || quoteProblem) && (
          <div className="flex flex-col gap-2 border-b border-line px-4 py-2.5 sm:px-5">
            {notes.length > 0 && (
              <Callout tone="info" action={<Button size="sm" variant="ghost" onClick={() => setNotes([])}>Got it</Button>}>
                <span data-testid="pos-recall-notes">{notes.join(" ")}</span>
              </Callout>
            )}
            {quoteProblem && <Callout tone="critical"><span data-testid="pos-price-problem">{quoteProblem}</span></Callout>}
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
          priced={priced?.lines ?? []}
          current={current}
          visibleLineColumns={columns}
          looseAllowed={Boolean(options.looseSale)}
          onChange={update}
          onRemove={remove}
          onFocusLine={setCurrent}
          onStep={step}
          onLeave={focusSearch}
          lastRates={lastRates}
          onInfo={(line) => (local ? needsConnection("Medicine information") : setInfo(line.item))}
          onAlternatives={(line) => (local ? needsConnection("Alternatives") : setWanted({ item: line.item, lineKey: line.key }))}
        />
        <BillServices
          services={services}
          priced={priced?.services ?? []}
          onChange={(next) => {
            dropPoints();
            setServices(next);
            edited();
          }}
        />
        <div className="flex flex-wrap gap-2 border-t border-line px-4 py-2 sm:px-5">
          <Button variant="outline" size="sm" disabled={Boolean(local)} onClick={() => setLayer("services")} data-testid="pos-services">Add a service <Kbd>Alt V</Kbd></Button>
          {options.convert && <Button variant="outline" size="sm" disabled={Boolean(local) || lines.length === 0} onClick={openConversions} data-testid="pos-convert">Lower-price equivalents <Kbd>Alt G</Kbd></Button>}
        </div>
        <PosKeyHints />
      </div>

      <aside aria-label="Bill" className="flex min-h-0 min-w-0 flex-col border-t border-line bg-paper lg:border-t-0">
        <div className="flex min-h-0 flex-1 flex-col overflow-y-auto">
          <PosCustomerCard
            customer={customer}
            onChange={chooseCustomer}
            open={layer === "customer"}
            onOpenChange={toggle("customer")}
            canSearch={(!local || offlineCustomers) && permissions.has("party.customer.view")}
            searchHere={local && offlineCustomers ? (text) => searchCustomers(local.catalogue, text) ?? [] : undefined}
            unknownHere={Boolean(local && customer.id && !customerInCopy(local.catalogue, customer.id))}
            canAdd={!local && permissions.has("party.customer.create")}
            onNew={newCustomer}
            onDone={focusSearch}
            walkIn={walkIn}
            genders={options.genders ?? []}
            onWalkInChange={(next) => {
              setWalkIn(next);
              edited();
            }}
            onEdit={() => setLayer("edit-customer")}
            onRepeats={() => setLayer("repeat-walk-ins")}
            nameNeeded={nameNeeded}
          />
          {!local && exchangeReturn && <ExchangeCredit returnId={exchangeReturn} total={total} onUse={applyExchange} />}
          {!local && customer.id && <VoucherReminder partyId={customer.id} branchId={branchId} />}
          {!local && customer.id && lines.length === 0 && (
            <div className="border-b border-line px-4 py-2.5 2xl:px-5">
              <Button variant="outline" size="sm" loading={lastBill.isPending} onClick={() => void repeatLast()} data-testid="pos-repeat">Repeat last bill <Kbd>Alt R</Kbd></Button>
            </div>
          )}
          {!local && <PosPrescriptionCard
            prescriptionId={prescriptionId}
            onChange={choosePrescription}
            branchId={branchId}
            itemIds={itemIds}
            doctor={doctor}
            onDoctorChange={(next) => {
              setDoctor(next);
              edited();
            }}
            open={layer === "prescription"}
            onOpenChange={toggle("prescription")}
            onDone={focusSearch}
          />}
          {!local && pharmacists.length > 0 && (
            <div className="flex items-center gap-2 border-b border-line px-4 py-2.5 text-[13px] text-ink-3 2xl:px-5" data-testid="pos-pharmacist">
              <span className="shrink-0">Pharmacist</span>
              <div className="ml-auto w-48">
                <Select
                  aria-label="Pharmacist"
                  value={pharmacistId || NO_PHARMACIST}
                  onValueChange={(v) => {
                    setChosenPharmacist(v === NO_PHARMACIST ? "" : v);
                    edited();
                  }}
                  options={[...(pharmacists.some((p) => p.id === options.myPharmacistId) ? [] : [{ value: NO_PHARMACIST, label: "Not recorded" }]), ...pharmacists.map((p) => ({ value: p.id ?? "", label: p.name ?? "" }))]}
                />
              </div>
            </div>
          )}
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
            {!local && <PosBenefits
              partyId={customer.id}
              discount={discount}
              total={total}
              applied={benefit}
              onApply={(next) => {
                setBenefit(next);
                setDiscount(next.pct);
                edited();
              }}
            />}
            {!local && <PosOffers
              code={coupon}
              quote={lines.length > 0 ? priced : undefined}
              onApply={(next) => {
                dropPoints();
                setCoupon(next);
                edited();
              }}
              onDone={focusSearch}
            />}
            {!validPct(discount) && <p role="alert" className="text-[12px] text-critical">Enter 0 to 100, up to 2 decimals.</p>}
            <PosTotals totals={lines.length + services.length > 0 ? priced?.totals : undefined} lineCount={lines.length} />
            {priced?.interState && lines.length + services.length > 0 && <p className="text-[12px] text-ink-3" data-testid="pos-inter-state">The customer&rsquo;s state is another one, so IGST is charged.</p>}
          </div>
          <PosPayment
            ref={payment}
            tenders={tenders}
            machines={machines}
            upiId={local ? local.catalogue.upiId : options.upiId}
            upiName={options.upiName}
            tender={tender}
            onChange={setTender}
            total={total}
            hasCustomer={Boolean(customer.id)}
            branchId={branchId}
            onSplit={() => { setExchange(null); setLayer("split"); }}
            splitDisabled={total === undefined}
            onSave={saveNow}
            billNo={billNo}
            online={!local && !practising}
            onPaidOnline={paidOnline}
            onSkipOnline={() => { if (canSave) void save(tendered.payments); }}
          />
        </div>
        <div className="sticky bottom-0 flex flex-col gap-2 border-t border-line bg-paper px-4 py-3 lg:static 2xl:px-5">
          {warnings.length > 0 && (
            <Callout tone={unread.length > 0 ? "warning" : "info"} action={<Button size="sm" variant="outline" onClick={() => { setWaiting(null); setLayer("safety"); }} data-testid="pos-safety-open">{unread.length > 0 ? "Review" : "See again"}</Button>}>
              <span data-testid="pos-safety-note">{unread.length > 0 ? `${unread.length} safety ${unread.length === 1 ? "warning" : "warnings"} to check.` : "Safety warnings confirmed."}</span>
            </Callout>
          )}
          {post.isError && layer !== "split" && <Callout tone="critical"><span data-testid="pos-save-error">{problemMessage(post.error, "Couldn't save the bill. Try again.")}</span></Callout>}
          <div className="grid grid-cols-[1fr_2fr] gap-2">
            <Button variant="outline" className="h-[42px] text-[14px]" onClick={() => void holdNow()} disabled={!canHold || lines.length === 0} loading={hold.isPending} data-testid="pos-hold">Hold <Kbd>F6</Kbd></Button>
            <Button className="h-[42px] text-[14.5px]" onClick={saveNow} disabled={!canSave} loading={post.isPending && layer !== "split"} data-testid="pos-pay">Save &amp; print <Kbd className="text-paper">F10</Kbd></Button>
          </div>
          {lines.length + services.length > 0 && <Button variant="link" className="self-center text-[12px]" onClick={() => { warnPaid(tender); clear(); focusSearch(); }} data-testid="pos-clear">Clear bill</Button>}
        </div>
      </aside>

      {wanted && (
        <SubstitutesDialog
          branchId={branchId}
          item={wanted.item}
          onClose={() => setWanted(null)}
          onClosed={focusSearch}
          onPick={(choice) => {
            // For a line already on the bill the choice takes its place; the quantity is asked again, packs may differ.
            if (wanted.lineKey) update(wanted.lineKey, { ...choice, qty: "1", loose: false, discountPct: "", fefoReason: "", bundle: undefined, convertedFrom: undefined });
            else addItem(choice);
            setWanted(null);
          }}
        />
      )}
      {layer === "split" && (
        <PaymentDialog
          open
          onOpenChange={toggle("split")}
          onClosed={focusSearch}
          total={total ?? priced?.totals?.grandTotal ?? "0"}
          tenders={tenders}
          machines={machines}
          hasCustomer={Boolean(customer.id)}
          branchId={branchId}
          pending={post.isPending}
          start={exchange ? { voucher: exchange.code, amount: rupees(paise(exchange.balance)) } : undefined}
          error={post.isError ? problemMessage(post.error, "Couldn't save the bill. Try again.") : null}
          online={!local && !practising}
          paidOnline={tender.paid ? { amount: tender.paid, reference: tender.reference } : undefined}
          onPaidOnline={(p) => setTender({ code: "UPI", received: "", reference: p.reference, paid: p.amount })}
          onSave={(payments) => void save(payments)}
        />
      )}
      {layer === "recall" && canRecall && (
        <RecallDialog
          branchId={branchId}
          looseSale={Boolean(options.looseSale)}
          onClose={() => setLayer(null)}
          onClosed={focusSearch}
          cutOff={Boolean(local)}
          here={heldHere}
          onRecallHere={(h) => void recallHere(h)}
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
      {layer === "return" && local && (
        <OfflineReturnDialog
          offline={local}
          onClose={() => setLayer(null)}
          onClosed={focusSearch}
          onKept={(returnKey, docNo, bill, refund) => {
            setSlip({
              kind: "RETURN",
              shop: options.branches?.find((b) => b.code === branchId)?.label ?? "",
              reference: returnKey,
              docNo,
              against: bill.docNo,
              at: formatInstantInZone(new Date().toISOString(), "Asia/Kolkata"),
              customer: customerName(bill.customer),
              quote: { lines: refund.lines.map((l) => ({ itemName: l.name, batchNo: l.batchNo, qty: l.qty, total: l.amount })), totals: { grandTotal: refund.total } },
              change: refund.total,
            });
            afterBill(hasCashDrawer, [{ tender: "CASH", amount: refund.total }], refund.total);
            setLayer(null);
          }}
        />
      )}
      {layer === "new-customer" && (
        <NewCustomerDialog
          seed={seed}
          patient={permissions.has("compliance.patient.manage") && options.healthConsent ? { genders: options.genders ?? [], consentText: options.healthConsent } : undefined}
          onClose={() => setLayer(null)}
          onClosed={focusSearch}
          onSaved={(next) => {
            chooseCustomer(next);
            setWalkIn(NO_WALK_IN);
            setLayer(null);
          }}
        />
      )}
      {layer === "edit-customer" && customer.id && (
        <EditCustomerDialog
          id={customer.id}
          onClose={() => {
            setLayer(null);
            // Allergies may have changed in the dialog, so this bill is checked again.
            void safety.refetch();
          }}
          onClosed={focusSearch}
          onSaved={(next) => {
            setCustomer(next);
            setLayer(null);
            toast.success("Customer changed.");
            void safety.refetch();
          }}
        />
      )}
      {layer === "repeat-walk-ins" && <RepeatWalkInsDialog onClose={() => setLayer(null)} onClosed={focusSearch} onSave={(r) => newCustomer(r.mobile ?? "", { name: r.name ?? "", address: "", age: "", gender: "" })} />}
      {layer === "services" && (
        <ServicesDialog
          canManage={Boolean(options.manageServices)}
          onClose={() => setLayer(null)}
          onClosed={focusSearch}
          onPick={(s) => {
            const id = s.id ?? "";
            if (!services.some((x) => x.serviceId === id)) {
              dropPoints();
              setServices([...services, { serviceId: id, name: s.name ?? "", qty: "1" }]);
              edited();
            }
            setLayer(null);
          }}
        />
      )}
      {layer === "convert" && (
        <ConversionDialog
          branchId={branchId}
          lines={lines}
          onClose={() => setLayer(null)}
          onClosed={focusSearch}
          onApply={(chosen) => {
            change(applyConversions(lines, chosen));
            setLayer(null);
          }}
        />
      )}
      {layer === "safety" && (
        <SafetyDialog
          warnings={warnings}
          mayConfirm={Boolean(local ? local.catalogue.confirmSafety : options.confirmSafety)}
          action={waiting ? "Confirm and save the bill" : "Confirm"}
          onClose={() => { setWaiting(null); setLayer(null); }}
          onClosed={focusSearch}
          onConfirm={(read) => {
            setConfirmed(read);
            setLayer(null);
            if (waiting) void save(waiting, read);
            setWaiting(null);
          }}
        />
      )}
      {layer === "help" && <ShortcutsDialog onClose={() => setLayer(null)} onClosed={focusSearch} />}
      {info && <ItemInfoDialog item={info} onClose={() => setInfo(null)} onClosed={focusSearch} />}
      {unknownCode && <UnknownBarcodeDialog code={unknownCode} canAdd={permissions.has("catalog.item.manage")} onClose={() => setUnknownCode("")} onClosed={focusSearch} />}
      {slip && <ProvisionalSlipDialog slip={slip} onClose={() => setSlip(null)} onClosed={focusSearch} />}
      {saved && <BillSavedDialog whatsapp={share.isPending ? "Sending the bill on WhatsApp…" : share.isError ? problemMessage(share.error, "Couldn't send the bill on WhatsApp.") : share.data ? (share.data.sent ? "Bill sent on WhatsApp." : `Not sent on WhatsApp: ${share.data.reason}`) : undefined} saved={saved} canPrint={permissions.has(PRINT_PERMISSION)} onClose={() => setSaved(null)} onClosed={focusSearch} />}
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
