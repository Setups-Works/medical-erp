/**
 * Customer receipt form (ACC-02, /finance/receipts): mirrors CustomerReceiptService / ReceiptRules in marunthagam-api. Money is
 * TEXT with up to 4 decimals (AGENTS.md rule 5) and is compared here as whole units of 1/10000 in BigInt, never as a
 * JS number. The API checks everything again, and also the part only it can know (the bill's open amount, the mode).
 */
import { z } from "zod";
import { moneyUnits, unitsText } from "./supplierPayment";

export const RECEIPT_MONEY_PATTERN = /^[0-9]{1,14}(\.[0-9]{1,4})?$/;
export const RECEIPT_MONEY_MESSAGE = "Enter an amount above 0, with up to 4 decimals.";
export const RECEIPT_REFERENCE_MAX = 200;
export const RECEIPT_CHEQUE_NO_MAX = 40;
export const RECEIPT_CHEQUE_BANK_MAX = 100;
export const RECEIPT_REASON_MAX = 200;
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

export type CustomerReceiptLimits = {
  /** Today in India (from the options), the base of the "not in the future" rule. */
  today?: string;
  maxFutureDays?: number;
  maxPdcDays?: number;
  maxAllocations?: number;
  referenceMax?: number;
  chequeNoMax?: number;
  chequeBankMax?: number;
  /** True when the payment-mode master marks cheque modes; false = cheque details are optional for every mode. */
  chequeModesConfigured?: boolean;
  /** Codes of the modes that are cheques (only meaningful when chequeModesConfigured). */
  chequeModeCodes?: string[];
};

const plusDays = (iso: string, days: number): string => {
  const d = new Date(`${iso}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
};

export function customerReceiptFormFor(limits: CustomerReceiptLimits = {}) {
  const referenceMax = limits.referenceMax ?? RECEIPT_REFERENCE_MAX;
  const chequeNoMax = limits.chequeNoMax ?? RECEIPT_CHEQUE_NO_MAX;
  const chequeBankMax = limits.chequeBankMax ?? RECEIPT_CHEQUE_BANK_MAX;
  const allocation = z.object({
    invoiceId: z.string().min(1),
    docNo: z.string(),
    open: z.string(),
    /** Blank = nothing allocated to this invoice. */
    amount: z.string().trim(),
  });
  return z
    .object({
      customerId: z.string().min(1, "Choose a customer."),
      branchId: z.string().min(1, "Choose the branch."),
      receiptDate: z.string().trim().regex(ISO_DATE, "Pick the receipt date."),
      amount: z.string().trim().refine((v) => (moneyUnits(v) ?? 0n) > 0n, RECEIPT_MONEY_MESSAGE),
      modeCode: z.string().min(1, "Choose how it was paid."),
      reference: z.string().trim().max(referenceMax, `Keep the reference under ${referenceMax} characters.`),
      chequeNo: z.string().trim().max(chequeNoMax, `Keep the cheque number under ${chequeNoMax} characters.`),
      chequeDate: z.string().trim().refine((v) => v === "" || ISO_DATE.test(v), "Pick the cheque date."),
      chequeBank: z.string().trim().max(chequeBankMax, `Keep the bank name under ${chequeBankMax} characters.`),
      allocations: z.array(allocation).max(limits.maxAllocations ?? 200, `Allocate to at most ${limits.maxAllocations ?? 200} invoices in one receipt.`),
    })
    .superRefine((v, ctx) => {
      if (limits.today && ISO_DATE.test(v.receiptDate) && v.receiptDate > plusDays(limits.today, limits.maxFutureDays ?? 0)) {
        ctx.addIssue({ code: "custom", path: ["receiptDate"], message: (limits.maxFutureDays ?? 0) === 0 ? "The receipt date can't be in the future." : `The receipt date can be at most ${limits.maxFutureDays} days ahead.` });
      }
      const some = Boolean(v.chequeNo || v.chequeDate || v.chequeBank);
      const all = Boolean(v.chequeNo && v.chequeDate && v.chequeBank);
      const chequeMode = Boolean(limits.chequeModesConfigured && limits.chequeModeCodes?.includes(v.modeCode));
      if ((some && !all) || (chequeMode && !all)) {
        const path = !v.chequeNo ? "chequeNo" : !v.chequeDate ? "chequeDate" : "chequeBank";
        ctx.addIssue({ code: "custom", path: [path], message: chequeMode ? "Enter the cheque number, date and bank." : "Enter the cheque number, date and bank together, or leave them all empty." });
      }
      if (all && limits.maxPdcDays && ISO_DATE.test(v.chequeDate) && ISO_DATE.test(v.receiptDate) && v.chequeDate > plusDays(v.receiptDate, limits.maxPdcDays)) {
        ctx.addIssue({ code: "custom", path: ["chequeDate"], message: `A cheque can be dated at most ${limits.maxPdcDays} days after the receipt.` });
      }
      const total = moneyUnits(v.amount) ?? 0n;
      let allocated = 0n;
      v.allocations.forEach((a, i) => {
        if (a.amount === "") return;
        const units = moneyUnits(a.amount);
        if (units === null || units === 0n) {
          ctx.addIssue({ code: "custom", path: ["allocations", i, "amount"], message: RECEIPT_MONEY_MESSAGE });
          return;
        }
        const open = moneyUnits(a.open);
        if (open !== null && units > open) ctx.addIssue({ code: "custom", path: ["allocations", i, "amount"], message: `Invoice ${a.docNo} has only ${a.open} still open.` });
        allocated += units;
      });
      if (allocated > total) ctx.addIssue({ code: "custom", path: ["amount"], message: `The invoices add up to ${unitsText(allocated)}, more than the receipt of ${unitsText(total)}.` });
    });
}

export type CustomerReceiptForm = z.input<ReturnType<typeof customerReceiptFormFor>>;
export type CustomerReceiptValues = z.output<ReturnType<typeof customerReceiptFormFor>>;

/** Reversing needs a reason (the API refuses an empty one). */
export const reverseReceiptForm = z.object({
  reason: z.string().trim().min(1, "Write why this receipt is being reversed.").max(RECEIPT_REASON_MAX, `Keep the reason under ${RECEIPT_REASON_MAX} characters.`),
});
export type ReverseReceiptValues = z.input<typeof reverseReceiptForm>;

/** The list filter: the dates are blank or yyyy-MM-dd, and From is not after To. */
export const customerReceiptFilter = z
  .object({ from: z.string().trim(), to: z.string().trim() })
  .superRefine((v, ctx) => {
    for (const k of ["from", "to"] as const) if (v[k] !== "" && !ISO_DATE.test(v[k])) ctx.addIssue({ code: "custom", path: [k], message: "Pick a date." });
    if (ISO_DATE.test(v.from) && ISO_DATE.test(v.to) && v.from > v.to) ctx.addIssue({ code: "custom", path: ["from"], message: "The From date must be on or before the To date." });
  });

/** Marking a cheque as bounced (ACC-14): the day it came back, the bank's reason, an optional note and bank charge. */
export const BOUNCE_NOTE_MAX = 200;
export const chequeBounceForm = z.object({
  bouncedOn: z.string().regex(ISO_DATE, "Choose the day the cheque came back."),
  reasonCode: z.string().trim().min(1, "Choose the reason the bank gave.").max(30),
  note: z.string().trim().max(BOUNCE_NOTE_MAX, `Keep the note under ${BOUNCE_NOTE_MAX} characters.`),
  charge: z.string().trim().refine((v) => v === "" || /^[0-9]{1,8}(\.[0-9]{1,2})?$/.test(v), "Use an amount with up to 2 decimals, like 250.00."),
});
export type ChequeBounceValues = z.input<typeof chequeBounceForm>;
