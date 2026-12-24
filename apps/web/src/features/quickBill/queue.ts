/**
 * Bills the phone counter could not send (MOB-06, ADR-0031). A phone browser has nowhere to keep an encrypted offline
 * copy, so nothing is priced offline and only what is safe to leave on the phone is kept: medicine and batch ids,
 * quantities, discounts and the payment split, under the bill's own Idempotency-Key. No customer, patient, prescription,
 * price list, password or token. The rules of what may wait are those of offline billing (ADR-0029).
 */
import type { PosBillRequest, PosQuote } from "@marunthagam/api-client";
import { useSyncExternalStore } from "react";
import { businessDate } from "@/features/pos/offline/engine";

export type QueuedBill = {
  /** The bill's client UUID, sent as its Idempotency-Key: however often it is sent, it is saved once. */
  key: string;
  userId: string;
  tenantId: string;
  queuedAt: string;
  /** What the customer paid, as the server's last quote said. */
  total: string;
  body: PosBillRequest;
  /** Why the server refused it; it then waits for a person. */
  problem?: string;
};

export type Owner = { id?: string; tenantId?: string } | null | undefined;

const KEY = "meno.quickbill.queue";
/** Only the server knows a gift voucher's balance and a customer's credit left. */
const SERVER_ONLY_TENDERS = ["VOUCHER", "CREDIT"];

/** Why this bill must not wait on the phone, or null. `quote`: the server's price of exactly this bill. */
export function queueBlock(body: PosBillRequest, quote: PosQuote | undefined): string | null {
  if (!quote) return "The server hasn't priced this bill, so it can't be saved without the connection.";
  if (body.payments?.some((p) => SERVER_ONLY_TENDERS.includes(p.tender))) return "Credit and gift vouchers need the connection.";
  if (body.partyId || body.prescriptionId || body.couponCode || body.services?.length || body.walkIn) return "A saved customer, prescription, coupon, service or walk-in record needs the connection.";
  if ((quote.onlineOnlyItemIds ?? []).length > 0) return "A medicine on this bill needs a prescription or a schedule register, which can't be checked offline. Save it when the connection returns.";
  return null;
}

/** Only these fields are written to the phone; a name typed on the bill never is. */
export const safeBody = (b: PosBillRequest): PosBillRequest => ({
  branchId: b.branchId,
  billDiscountPct: b.billDiscountPct,
  safetyConfirmed: b.safetyConfirmed,
  lines: (b.lines ?? []).map((l) => ({ itemId: l.itemId, batchId: l.batchId, qty: l.qty, looseQty: l.looseQty, discountPct: l.discountPct, fefoReason: l.fefoReason })),
  payments: b.payments?.map((p) => ({ tender: p.tender, amount: p.amount, reference: p.reference })),
});

const listeners = new Set<() => void>();
let cache: { raw: string | null; all: QueuedBill[] } = { raw: null, all: [] };

function all(): QueuedBill[] {
  const raw = typeof window === "undefined" ? null : localStorage.getItem(KEY);
  if (raw !== cache.raw) {
    let parsed: QueuedBill[] = [];
    try {
      parsed = raw ? (JSON.parse(raw) as QueuedBill[]) : [];
    } catch {
      parsed = [];
    }
    cache = { raw, all: parsed };
  }
  return cache.all;
}

function write(next: QueuedBill[]): void {
  if (next.length === 0) localStorage.removeItem(KEY);
  else localStorage.setItem(KEY, JSON.stringify(next));
  listeners.forEach((l) => l());
}

/** False when the phone would not keep it (storage full or blocked): the screen must not claim otherwise. */
export function enqueue(bill: QueuedBill): boolean {
  try {
    write([...all().filter((b) => b.key !== bill.key), { ...bill, body: safeBody(bill.body) }]);
    return true;
  } catch {
    return false;
  }
}

export const removeQueued = (key: string): void => write(all().filter((b) => b.key !== key));
export const markQueued = (key: string, problem: string | undefined): void => write(all().map((b) => (b.key === key ? { ...b, problem } : b)));
/** Only the person who made a bill, in the same business, sees and sends it. */
export const queuedFor = (who: Owner): QueuedBill[] => (who?.id ? all().filter((b) => b.userId === who.id && b.tenantId === who.tenantId) : []);

const subscribe = (listener: () => void) => {
  listeners.add(listener);
  window.addEventListener("storage", listener);
  return () => {
    listeners.delete(listener);
    window.removeEventListener("storage", listener);
  };
};
const NONE: QueuedBill[] = [];
export function useQueuedBills(who: Owner): QueuedBill[] {
  const every = useSyncExternalStore(subscribe, all, () => NONE);
  return who?.id ? every.filter((b) => b.userId === who.id && b.tenantId === who.tenantId) : NONE;
}

/** The server dates a bill when it arrives, so one kept on an earlier day is not sent without a person's word. */
export function fromEarlierDay(bill: QueuedBill, now: Date): boolean {
  return businessDate(new Date(bill.queuedAt)) < businessDate(now);
}
