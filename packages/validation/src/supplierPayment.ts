/**
 * Supplier payment form (ACC-02, /finance/payments): mirrors SupplierPaymentService / PaymentRules in marunthagam-api. Money is
 * TEXT with up to 4 decimals (AGENTS.md rule 5) and is compared here as whole units of 1/10000 in BigInt, never as a
 * JS number. The API checks everything again, and also the part only it can know (the bill's open amount, the mode).
 */
import { z } from "zod";

export const PAYMENT_MONEY_PATTERN = /^[0-9]{1,14}(\.[0-9]{1,4})?$/;
export const PAYMENT_MONEY_MESSAGE = "Enter an amount above 0, with up to 4 decimals.";
export const PAYMENT_REFERENCE_MAX = 200;
export const PAYMENT_CHEQUE_NO_MAX = 40;
export const PAYMENT_CHEQUE_BANK_MAX = 100;
export const PAYMENT_REASON_MAX = 200;
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** "1250.5" as 12505000 (units of 1/10000), or null when it is not money text. Exact; no floating point. */
export function moneyUnits(text: string): bigint | null {
  const t = text.trim();
  if (!PAYMENT_MONEY_PATTERN.test(t)) return null;
  const [whole = "0", frac = ""] = t.split(".");
  return BigInt(whole) * 10_000n + BigInt(frac.padEnd(4, "0"));
}

/** The text of a count of 1/10000 units, always with 4 decimals ("12505000" -> "1250.5000"). */
export function unitsText(units: bigint): string {
  const negative = units < 0n;
  const abs = negative ? -units : units;
  const whole = abs / 10_000n;
  const frac = (abs % 10_000n).toString().padStart(4, "0");
  return `${negative ? "-" : ""}${whole.toString()}.${frac}`;
}

export type SupplierPaymentLimits = {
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

export function supplierPaymentFormFor(limits: SupplierPaymentLimits = {}) {
  const referenceMax = limits.referenceMax ?? PAYMENT_REFERENCE_MAX;
  const chequeNoMax = limits.chequeNoMax ?? PAYMENT_CHEQUE_NO_MAX;
  const chequeBankMax = limits.chequeBankMax ?? PAYMENT_CHEQUE_BANK_MAX;
  const allocation = z.object({
    invoiceId: z.string().min(1),
    docNo: z.string(),
    open: z.string(),
    /** Blank = nothing allocated to this bill. */
    amount: z.string().trim(),
  });
  return z
    .object({
      supplierId: z.string().min(1, "Choose a supplier."),
      branchId: z.string().min(1, "Choose the branch."),
      paymentDate: z.string().trim().regex(ISO_DATE, "Pick the payment date."),
      amount: z.string().trim().refine((v) => (moneyUnits(v) ?? 0n) > 0n, PAYMENT_MONEY_MESSAGE),
      modeCode: z.string().min(1, "Choose how it was paid."),
      reference: z.string().trim().max(referenceMax, `Keep the reference under ${referenceMax} characters.`),
      chequeNo: z.string().trim().max(chequeNoMax, `Keep the cheque number under ${chequeNoMax} characters.`),
      chequeDate: z.string().trim().refine((v) => v === "" || ISO_DATE.test(v), "Pick the cheque date."),
      chequeBank: z.string().trim().max(chequeBankMax, `Keep the bank name under ${chequeBankMax} characters.`),
      allocations: z.array(allocation).max(limits.maxAllocations ?? 200, `Allocate to at most ${limits.maxAllocations ?? 200} bills in one payment.`),
    })
    .superRefine((v, ctx) => {
      if (limits.today && ISO_DATE.test(v.paymentDate) && v.paymentDate > plusDays(limits.today, limits.maxFutureDays ?? 0)) {
        ctx.addIssue({ code: "custom", path: ["paymentDate"], message: (limits.maxFutureDays ?? 0) === 0 ? "The payment date can't be in the future." : `The payment date can be at most ${limits.maxFutureDays} days ahead.` });
      }
      const some = Boolean(v.chequeNo || v.chequeDate || v.chequeBank);
      const all = Boolean(v.chequeNo && v.chequeDate && v.chequeBank);
      const chequeMode = Boolean(limits.chequeModesConfigured && limits.chequeModeCodes?.includes(v.modeCode));
      if ((some && !all) || (chequeMode && !all)) {
        const path = !v.chequeNo ? "chequeNo" : !v.chequeDate ? "chequeDate" : "chequeBank";
        ctx.addIssue({ code: "custom", path: [path], message: chequeMode ? "Enter the cheque number, date and bank." : "Enter the cheque number, date and bank together, or leave them all empty." });
      }
      if (all && limits.maxPdcDays && ISO_DATE.test(v.chequeDate) && ISO_DATE.test(v.paymentDate) && v.chequeDate > plusDays(v.paymentDate, limits.maxPdcDays)) {
        ctx.addIssue({ code: "custom", path: ["chequeDate"], message: `A cheque can be dated at most ${limits.maxPdcDays} days after the payment.` });
      }
      const total = moneyUnits(v.amount) ?? 0n;
      let allocated = 0n;
      v.allocations.forEach((a, i) => {
        if (a.amount === "") return;
        const units = moneyUnits(a.amount);
        if (units === null || units === 0n) {
          ctx.addIssue({ code: "custom", path: ["allocations", i, "amount"], message: PAYMENT_MONEY_MESSAGE });
          return;
        }
        const open = moneyUnits(a.open);
        if (open !== null && units > open) ctx.addIssue({ code: "custom", path: ["allocations", i, "amount"], message: `Bill ${a.docNo} has only ${a.open} still open.` });
        allocated += units;
      });
      if (allocated > total) ctx.addIssue({ code: "custom", path: ["amount"], message: `The bills add up to ${unitsText(allocated)}, more than the payment of ${unitsText(total)}.` });
    });
}

export type SupplierPaymentForm = z.input<ReturnType<typeof supplierPaymentFormFor>>;
export type SupplierPaymentValues = z.output<ReturnType<typeof supplierPaymentFormFor>>;

/** Reversing needs a reason (the API refuses an empty one). */
export const reversePaymentForm = z.object({
  reason: z.string().trim().min(1, "Write why this payment is being reversed.").max(PAYMENT_REASON_MAX, `Keep the reason under ${PAYMENT_REASON_MAX} characters.`),
});
export type ReversePaymentValues = z.input<typeof reversePaymentForm>;

/** The list filter: the dates are blank or yyyy-MM-dd, and From is not after To. */
export const supplierPaymentFilter = z
  .object({ from: z.string().trim(), to: z.string().trim() })
  .superRefine((v, ctx) => {
    for (const k of ["from", "to"] as const) if (v[k] !== "" && !ISO_DATE.test(v[k])) ctx.addIssue({ code: "custom", path: [k], message: "Pick a date." });
    if (ISO_DATE.test(v.from) && ISO_DATE.test(v.to) && v.from > v.to) ctx.addIssue({ code: "custom", path: ["from"], message: "The From date must be on or before the To date." });
  });
