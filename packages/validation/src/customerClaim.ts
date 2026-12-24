/**
 * Customer (retailer) claim (WHS-13): mirrors CustomerClaimRules / CustomerClaimService in marunthagam-api and the
 * customer_claim constraints (V202612191400). A claim is a record: it moves no stock and posts no credit note.
 * Quantities, rates and amounts stay strings (AGENTS.md rule 5). Quantity, rate and credit-amount shapes are the
 * supplier claim's (same patterns, same messages); the limits come from `GET /customer-claims/options`, the
 * fallbacks are used until it has answered.
 */
import { z } from "zod";
import { CLAIM_AMOUNT_MESSAGE, CLAIM_AMOUNT_PATTERN, CLAIM_QTY_MESSAGE, CLAIM_QTY_PATTERN, CLAIM_RATE_MESSAGE, CLAIM_RATE_PATTERN, CLAIM_DEFAULT_BATCH_NO_MAX, CLAIM_DEFAULT_CREDIT_NOTE_NO_MAX, CLAIM_DEFAULT_LINE_NOTES_MAX, CLAIM_DEFAULT_MAX_LINES, CLAIM_DEFAULT_NOTES_MAX } from "./supplierClaim";

export const CUSTOMER_CLAIM_DEFAULT_INVOICE_REF_MAX = 40;

/** Claim types whose extra fields and window come from the tenant's return policy (settings returns.retailer_*). */
export const CUSTOMER_CLAIM_EXPIRY_TYPE = "EXPIRY_RETURN";
export const CUSTOMER_CLAIM_BREAKAGE_TYPE = "BREAKAGE_RETURN";

/** The tenant's return policy, as `GET /customer-claims/options` returns it. Off until the tenant switches it on. */
export type CustomerClaimPolicy = {
  expiryEnabled: boolean;
  expiryDaysBefore: number;
  expiryDaysAfter: number;
  breakageEnabled: boolean;
  breakageDays: number;
};

const localToday = () => {
  const n = new Date();
  return `${n.getFullYear()}-${String(n.getMonth() + 1).padStart(2, "0")}-${String(n.getDate()).padStart(2, "0")}`;
};

const dayShift = (iso: string, days: number) => {
  const d = new Date(`${iso}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
};

export type CustomerClaimLimits = {
  maxLines?: number;
  notesMaxLength?: number;
  lineNotesMaxLength?: number;
  batchNoMaxLength?: number;
  invoiceRefMaxLength?: number;
  /** The person works at more than one branch, so the claim must say which. */
  branchRequired?: boolean;
  policy?: CustomerClaimPolicy;
  /** Today as yyyy-mm-dd; the form's tests pin it. */
  today?: string;
};

const positive = (pattern: RegExp, message: string) =>
  z
    .string()
    .trim()
    .refine((v) => pattern.test(v) && /[1-9]/.test(v), message);

/** Builds the record-a-claim form schema with the API's own limits (options). */
export function customerClaimFormFor(limits: CustomerClaimLimits = {}) {
  const maxLines = limits.maxLines ?? CLAIM_DEFAULT_MAX_LINES;
  const notesMax = limits.notesMaxLength ?? CLAIM_DEFAULT_NOTES_MAX;
  const lineNotesMax = limits.lineNotesMaxLength ?? CLAIM_DEFAULT_LINE_NOTES_MAX;
  const batchMax = limits.batchNoMaxLength ?? CLAIM_DEFAULT_BATCH_NO_MAX;
  const refMax = limits.invoiceRefMaxLength ?? CUSTOMER_CLAIM_DEFAULT_INVOICE_REF_MAX;
  const line = z.object({
    itemId: z.string().min(1, "Choose the medicine."),
    itemName: z.string(),
    // The batch is optional: a short supply or a rate difference may not be about one batch.
    batchNo: z.string().trim().max(batchMax, `The batch number can be up to ${batchMax} characters.`),
    expiryDate: z.string(),
    qty: positive(CLAIM_QTY_PATTERN, CLAIM_QTY_MESSAGE),
    rate: positive(CLAIM_RATE_PATTERN, CLAIM_RATE_MESSAGE),
    notes: z.string().max(lineNotesMax, `Notes can be up to ${lineNotesMax} characters.`),
  });
  return z
    .object({
      customerId: z.string().min(1, "Choose a customer."),
      branchId: z.string(),
      claimType: z.string().min(1, "Choose what the claim is for."),
      invoiceRef: z.string().trim().max(refMax, `The bill number can be up to ${refMax} characters.`),
      invoiceDate: z.string(),
      notes: z.string().max(notesMax, `Notes can be up to ${notesMax} characters.`),
      lines: z
        .array(line)
        .min(1, "Add at least one medicine to the claim.")
        .max(maxLines, `A claim can have at most ${maxLines} lines. Split it into two claims.`),
    })
    .superRefine((v, ctx) => {
      if (limits.branchRequired && !v.branchId) ctx.addIssue({ code: "custom", path: ["branchId"], message: "Choose the branch the claim is recorded at." });
      const today = limits.today ?? localToday();
      const policy = limits.policy;
      if (v.invoiceDate && v.invoiceDate > today) ctx.addIssue({ code: "custom", path: ["invoiceDate"], message: "The bill date can't be after today." });
      if (v.claimType === CUSTOMER_CLAIM_EXPIRY_TYPE) {
        if (policy && !policy.expiryEnabled) ctx.addIssue({ code: "custom", path: ["claimType"], message: "Expiry returns from retailers are not switched on. Ask the owner to turn them on in Settings." });
        v.lines.forEach((l, i) => {
          if (!l.expiryDate) ctx.addIssue({ code: "custom", path: ["lines", i, "expiryDate"], message: "Enter the expiry date of the batch." });
          else if (policy && l.expiryDate > dayShift(today, policy.expiryDaysBefore)) ctx.addIssue({ code: "custom", path: ["lines", i, "expiryDate"], message: `We take back stock that expires within ${policy.expiryDaysBefore} days. This batch expires later than that.` });
          else if (policy && l.expiryDate < dayShift(today, -policy.expiryDaysAfter)) ctx.addIssue({ code: "custom", path: ["lines", i, "expiryDate"], message: `We take back stock that expired up to ${policy.expiryDaysAfter} days ago. This batch expired earlier than that.` });
        });
      }
      if (v.claimType === CUSTOMER_CLAIM_BREAKAGE_TYPE) {
        if (policy && !policy.breakageEnabled) ctx.addIssue({ code: "custom", path: ["claimType"], message: "Breakage returns from retailers are not switched on. Ask the owner to turn them on in Settings." });
        if (!v.invoiceDate) ctx.addIssue({ code: "custom", path: ["invoiceDate"], message: "Enter the date of the retailer's bill." });
        else if (policy && v.invoiceDate <= today && dayShift(v.invoiceDate, policy.breakageDays) < today) ctx.addIssue({ code: "custom", path: ["invoiceDate"], message: `Breakage must be reported within ${policy.breakageDays} days of the bill.` });
      }
      const seen = new Set<string>();
      v.lines.forEach((l, i) => {
        if (!l.itemId) return;
        const key = `${l.itemId}|${l.batchNo.trim().toLowerCase()}`;
        if (seen.has(key)) ctx.addIssue({ code: "custom", path: ["lines", i, "batchNo"], message: "This medicine with the same batch is already on the claim. Add its quantity to that line instead." });
        seen.add(key);
      });
    });
}

export const customerClaimForm = customerClaimFormFor();
export type CustomerClaimForm = z.input<typeof customerClaimForm>;
export type CustomerClaimValues = z.output<typeof customerClaimForm>;

/** The credit note we gave: number (1 to `noMax` characters), date (not after today, not before the claim date) and the amount credited (above 0; may differ from the amount claimed). */
export function resolveCustomerClaimFormFor(opts: { claimDate: string; noMax?: number; today?: string }) {
  const noMax = opts.noMax ?? CLAIM_DEFAULT_CREDIT_NOTE_NO_MAX;
  return z
    .object({
      creditNoteNo: z.string().trim().min(1, "Enter the credit note number.").max(noMax, `Use at most ${noMax} characters.`),
      creditNoteDate: z.string().min(1, "Enter the date on the credit note."),
      creditAmount: positive(CLAIM_AMOUNT_PATTERN, CLAIM_AMOUNT_MESSAGE),
    })
    .superRefine((v, ctx) => {
      const today = opts.today ?? localToday();
      if (v.creditNoteDate && v.creditNoteDate > today) ctx.addIssue({ code: "custom", path: ["creditNoteDate"], message: "The credit note date can't be after today." });
      else if (v.creditNoteDate && v.creditNoteDate < opts.claimDate) ctx.addIssue({ code: "custom", path: ["creditNoteDate"], message: "The credit note date can't be before the claim was recorded." });
    });
}
export type ResolveCustomerClaimForm = z.input<ReturnType<typeof resolveCustomerClaimFormFor>>;
