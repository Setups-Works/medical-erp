/** Saved customers and credit from the offline copy (POS-15, ADR-0034). Pure. */
import type { OfflineCustomer, PosBillRequest } from "@marunthagam/api-client";
import { d, fixed, type Dec } from "@marunthagam/billing-engine";
import { formatMoney } from "@marunthagam/ui";
import type { OfflineCopy } from "@/features/offline/types";

const CREDIT = "CREDIT";
const FOUND_MAX = 200;

export const customerInCopy = (c: OfflineCopy, id: string): OfflineCustomer | undefined => c.extras?.customers?.find((x) => x.id === id);

/** By name or phone, everyone when nothing is typed; null when this computer holds no customers. */
export function searchCustomers(c: OfflineCopy, text: string): OfflineCustomer[] | null {
  const all = c.extras?.customers;
  if (!all) return null;
  const q = text.trim().toLowerCase();
  const digits = q.replace(/\D/g, "");
  return all.filter((x) => (x.name ?? "").toLowerCase().includes(q) || (digits.length >= 1 && (x.phone ?? "").includes(digits))).slice(0, FOUND_MAX);
}

/** The payment modes the counter can take without the server; credit only with customers to give it to. */
export const offlineTenders = (c: OfflineCopy) => [...(c.tenders ?? []), ...(c.extras?.credit && c.extras.customers?.length ? [c.extras.credit] : [])];

const onCredit = (bill: Pick<PosBillRequest, "payments">): Dec => (bill.payments ?? []).filter((p) => p.tender === CREDIT).reduce((sum, p) => sum.plus(p.amount || "0"), d(0));

/** Why this bill can't go on credit, or null. Credit bills still waiting on this computer count. */
export function creditProblem(c: OfflineCopy, waiting: readonly string[], bill: Pick<PosBillRequest, "partyId" | "payments">): string | null {
  const wanted = onCredit(bill);
  if (wanted.isZero()) return null;
  const customer = bill.partyId ? customerInCopy(c, bill.partyId) : undefined;
  if (!customer) return "Credit needs a saved customer that this computer knows. Press F3.";
  if (customer.creditLeft == null) return null;
  const given = waiting.reduce((sum, payload) => {
    try {
      const b = JSON.parse(payload) as PosBillRequest;
      return b.partyId === customer.id ? sum.plus(onCredit(b)) : sum;
    } catch {
      return sum;
    }
  }, d(0));
  const left = d(customer.creditLeft).minus(given);
  if (wanted.lessThanOrEqualTo(left)) return null;
  return `${customer.name} has ${left.greaterThan(0) ? formatMoney(fixed(left, 2)) : "no credit"} left. An override needs the connection.`;
}
