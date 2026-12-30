import type { PosOptions } from "@marunthagam/api-client";
import { voucherCode } from "@marunthagam/validation";

export type Payment = { tender: string; amount: string; reference?: string; /** The card machine that took it (ADM-02). */ terminalId?: string };

export type CardMachine = NonNullable<PosOptions["cardTerminals"]>[number];
export const CARD = "CARD";

/** The machines in use at the branch; an older API sends none. */
export const machinesAt = (options: PosOptions, branchId: string | undefined): CardMachine[] => (options.cardTerminals ?? []).filter((m) => m.branchId === branchId);
/** With one machine there is nothing to choose. */
export const onlyMachine = (machines: CardMachine[]) => (machines.length === 1 ? machines[0]!.id : undefined);

export const AMOUNT = /^\d{1,9}(\.\d{1,2})?$/;

/** Money as whole paise, so nothing is ever added up in floating point. */
export const paise = (value: string) => {
  const [rupees = "0", fraction = ""] = value.split(".");
  return BigInt(rupees) * 100n + BigInt((fraction + "00").slice(0, 2));
};
export const rupees = (value: bigint) => `${value / 100n}.${String(value % 100n).padStart(2, "0")}`;

/** The whole bill in one mode. A bill of ₹0 (all discount) takes no payment: the API refuses an amount of 0. */
export const wholeBill = (tender: string, total: string, reference?: string, terminalId?: string): Payment[] =>
  paise(total) === 0n ? [] : [{ tender, amount: rupees(paise(total)), reference, ...(terminalId ? { terminalId } : {}) }];

/** POS-08: the link inside the UPI QR, with the amount, so the customer's app only asks for their PIN. Null when there is nothing to pay. */
export function upiLink(upiId: string | undefined, payee: string | undefined, total: string | undefined): string | null {
  if (!upiId || total === undefined || paise(total) <= 0n) return null;
  return `upi://pay?pa=${encodeURIComponent(upiId)}&pn=${encodeURIComponent(payee ?? "")}&am=${rupees(paise(total))}&cu=INR`;
}

/** The API's code for paying with a gift voucher (CRM-09); its reference is the code on the voucher. */
export const VOUCHER = "VOUCHER";
export const VOUCHER_CODE_NEEDED = "Enter the 12 letters and digits on the voucher.";

/** One payment mode chosen beside the bill. For cash, an empty box means the exact amount. */
export type Tender = { code: string; received: string; reference: string; /** What Razorpay confirmed for this bill (POS-08); the reference is then its payment id. */ paid?: string; terminalId?: string };

/** What to post for the chosen mode, or why it can't be posted yet. */
export function tenderPayments(tender: Tender, total: string, hasCustomer: boolean): { payments: Payment[]; change: string } | { problem: string } {
  if (tender.code === "CREDIT" && !hasCustomer) return { problem: "Credit needs a customer. Press F3." };
  if (tender.code === VOUCHER && voucherCode(tender.reference) === null) return { problem: VOUCHER_CODE_NEEDED };
  if (tender.paid && paise(tender.paid) !== paise(total)) {
    return { problem: `₹${rupees(paise(tender.paid))} is already paid online (${tender.reference}), but the bill is now ₹${rupees(paise(total))}. Change the bill back, or press Split and enter that number with the UPI amount.` };
  }
  if (tender.code !== "CASH") return { payments: wholeBill(tender.code, total, tender.code === "CREDIT" ? undefined : tender.reference.trim() || undefined, tender.code === CARD ? tender.terminalId : undefined), change: "0.00" };
  if (tender.received === "") return { payments: wholeBill("CASH", total), change: "0.00" };
  if (!AMOUNT.test(tender.received)) return { problem: "Enter an amount with up to 2 decimals." };
  const change = paise(tender.received) - paise(total);
  if (change < 0n) return { problem: `Short by ₹${rupees(-change)}.` };
  return { payments: paise(total) === 0n ? [] : [{ tender: "CASH", amount: tender.received }], change: rupees(paise(total) === 0n ? 0n : change) };
}
