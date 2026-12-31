/**
 * Goods taken back without a connection (RET-01, POS-15): against a recent bill of the offline copy or one still waiting on
 * this computer, refunded in cash. The amounts are the server's own: the sold line's total by quantity, to 4 decimals, then
 * the sum to paise. Pure.
 */
import type { PosBillRequest } from "@marunthagam/api-client";
import { Dec, d, fixed, round } from "@marunthagam/billing-engine";
import type { OfflineCopy, WaitingBill } from "@/features/offline/types";
import { businessDate } from "./engine";

export type SoldLine = { lineNo: number; name: string; batchNo: string; sold: string; left: string; total: string };
export type SoldBill = { invoiceId?: string; billKey?: string; docNo: string; date: string; customer: string; lines: SoldLine[] };
export type ReturnChoice = { lineNo: number; qty: string; saleable: boolean };

/** What the counter writes on a bill it keeps, so its goods can come back before it is sent. */
export type KeptLine = { name?: string; batchNo?: string; qty?: string; total?: string };

type Kept = Partial<PosBillRequest> & {
  kind?: string;
  invoiceId?: string;
  billKey?: string;
  returnLines?: { lineNo: number; qty: string }[];
  offline?: { docNo?: string; lines?: KeptLine[] };
};

const QTY = /^\d{1,9}(\.\d{1,4})?$/;
const NOT_MONEY = ["CREDIT", "VOUCHER"];

const parse = (payload: string): Kept | null => {
  try {
    return JSON.parse(payload) as Kept;
  } catch {
    return null;
  }
};

/** The bills goods can come back against, newest first; null when this person or server doesn't take returns offline. */
export function soldBills(c: OfflineCopy, waiting: readonly WaitingBill[]): SoldBill[] | null {
  const returns = c.extras?.returns;
  if (!returns) return null;
  const kept = waiting.map((w) => ({ ...w, body: parse(w.payload) }));
  const back = new Map<string, Dec>();
  for (const { body } of kept) {
    if (body?.kind !== "RETURN") continue;
    for (const l of body.returnLines ?? []) {
      const at = `${body.billKey ?? body.invoiceId}:${l.lineNo}`;
      back.set(at, (back.get(at) ?? d(0)).plus(l.qty));
    }
  }
  const left = (ref: string | undefined, lineNo: number, qty: string, returned: string) =>
    Dec.max(d(qty).minus(returned).minus(back.get(`${ref}:${lineNo}`) ?? 0), 0).toString();

  const here: SoldBill[] = kept.flatMap(({ key, body, issuedAt }) => {
    const lines = body?.offline?.lines;
    if (!body || body.kind || !lines?.length || body.payments?.some((p) => NOT_MONEY.includes(p.tender))) return [];
    return [{
      billKey: key,
      docNo: body.offline?.docNo ?? `Ref ${key.slice(0, 8).toUpperCase()}`,
      date: businessDate(new Date(issuedAt ?? Date.now())),
      customer: body.customerName ?? c.extras?.customers?.find((x) => x.id === body.partyId)?.name ?? "",
      lines: lines.map((l, i) => ({ lineNo: i + 1, name: l.name ?? "", batchNo: l.batchNo ?? "", sold: l.qty ?? "0", left: left(key, i + 1, l.qty ?? "0", "0"), total: l.total ?? "0" })),
    }];
  });
  const waitingKeys = new Set(here.map((b) => b.billKey));
  const synced = (returns.bills ?? []).filter((b) => !b.key || !waitingKeys.has(b.key)).map((b) => ({
    invoiceId: b.id,
    billKey: b.key,
    docNo: b.docNo ?? "",
    date: b.docDate ?? "",
    customer: b.customerName ?? "",
    lines: (b.lines ?? []).map((l) => ({
      lineNo: l.lineNo ?? 0, name: l.itemName ?? "", batchNo: l.batchNo ?? "", sold: l.qty ?? "0", total: l.total ?? "0",
      left: left(b.key ?? b.id, l.lineNo ?? 0, l.qty ?? "0", l.returnedQty ?? "0"),
    })),
  }));
  return [...here.reverse(), ...synced].filter((b) => b.lines.some((l) => d(l.left).greaterThan(0)));
}

/** By bill number, customer or medicine. */
export function searchSold(bills: readonly SoldBill[], text: string): SoldBill[] {
  const q = text.trim().toLowerCase();
  return q ? bills.filter((b) => [b.docNo, b.customer, ...b.lines.map((l) => l.name)].some((v) => v.toLowerCase().includes(q))) : [...bills];
}

const amountOf = (line: SoldLine, qty: string) => round(d(line.total).times(qty).div(line.sold), 4);

export type Refund = { total: string; lines: (SoldLine & { qty: string; amount: string; saleable: boolean })[] };

/** What goes back to the customer, or why it can't. */
export function refundOf(c: OfflineCopy, bill: SoldBill, choices: readonly ReturnChoice[]): Refund | { problem: string } {
  const chosen = choices.filter((x) => x.qty.trim() !== "");
  if (chosen.length === 0) return { problem: "Enter how much of a medicine came back." };
  const lines: Refund["lines"] = [];
  for (const { lineNo, qty, saleable } of chosen) {
    const line = bill.lines.find((l) => l.lineNo === lineNo);
    if (!line) return { problem: "Choose a medicine of this bill." };
    if (!QTY.test(qty.trim()) || d(qty.trim()).lessThanOrEqualTo(0)) return { problem: `Enter a quantity above 0 for ${line.name}.` };
    if (d(qty.trim()).greaterThan(line.left)) return { problem: `Only ${line.left} of ${line.name} can still come back.` };
    lines.push({ ...line, qty: d(qty.trim()).toString(), saleable, amount: fixed(amountOf(line, qty.trim()), 2) });
  }
  const total = round(lines.reduce((sum, l) => sum.plus(amountOf(l, l.qty)), d(0)), 2);
  if (total.lessThanOrEqualTo(0)) return { problem: "There is nothing to give back for this." };
  const above = c.extras?.returns?.approvalAbove;
  if (above != null && total.greaterThan(above)) return { problem: "A return of this value needs a manager's approval, which needs the connection." };
  return { total: fixed(total, 2), lines };
}

/** The document that is signed and kept. `returnLines`, not `lines`: these take nothing from the stock of the copy. */
export const returnBody = (branchId: string, bill: SoldBill, reasonCode: string, refund: Refund) => ({
  kind: "RETURN" as const,
  branchId,
  invoiceId: bill.invoiceId,
  billKey: bill.billKey,
  reasonCode,
  returnLines: refund.lines.map((l) => ({ lineNo: l.lineNo, qty: l.qty, saleable: l.saleable })),
});
