/**
 * Supplier claim (RET-04): mirrors SupplierClaimRules / SupplierClaimService in marunthagam-api and the supplier_claim
 * constraints (V202612081000). A claim is a record: it takes no stock and posts no voucher. Quantities, rates and
 * amounts stay strings (AGENTS.md rule 5). The limits (lines, notes, batch, reason) come from
 * `GET /supplier-claims/options`; the fallbacks are used until it has answered.
 */
import { z } from "zod";

/** Quantity: above 0, below 100000, up to 3 decimals. Same pattern and message as SupplierClaimRules. */
export const CLAIM_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
export const CLAIM_QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";
/** Rate claimed per unit: above 0, below 1000000, up to 4 decimals. */
export const CLAIM_RATE_PATTERN = /^(0|[1-9][0-9]{0,5})(\.[0-9]{1,4})?$/;
export const CLAIM_RATE_MESSAGE = "Enter a rate above 0 and below 1000000, with up to 4 decimals.";
/** Credit amount: above 0, below 10000000000, up to 4 decimals. */
export const CLAIM_AMOUNT_PATTERN = /^(0|[1-9][0-9]{0,9})(\.[0-9]{1,4})?$/;
export const CLAIM_AMOUNT_MESSAGE = "Enter an amount above 0, with up to 4 decimals.";
export const CLAIM_DEFAULT_MAX_LINES = 200;
export const CLAIM_DEFAULT_NOTES_MAX = 500;
export const CLAIM_DEFAULT_LINE_NOTES_MAX = 200;
export const CLAIM_DEFAULT_BATCH_NO_MAX = 30;
export const CLAIM_DEFAULT_REASON_MAX = 200;
export const CLAIM_DEFAULT_CREDIT_NOTE_NO_MAX = 40;

export type SupplierClaimLimits = {
  maxLines?: number;
  notesMaxLength?: number;
  lineNotesMaxLength?: number;
  batchNoMaxLength?: number;
  /** The person works at more than one branch, so the claim must say which. */
  branchRequired?: boolean;
};

const positive = (pattern: RegExp, message: string) =>
  z
    .string()
    .trim()
    .refine((v) => pattern.test(v) && /[1-9]/.test(v), message);

/** Builds the raise-a-claim form schema with the API's own limits (options). */
export function supplierClaimFormFor(limits: SupplierClaimLimits = {}) {
  const maxLines = limits.maxLines ?? CLAIM_DEFAULT_MAX_LINES;
  const notesMax = limits.notesMaxLength ?? CLAIM_DEFAULT_NOTES_MAX;
  const lineNotesMax = limits.lineNotesMaxLength ?? CLAIM_DEFAULT_LINE_NOTES_MAX;
  const batchMax = limits.batchNoMaxLength ?? CLAIM_DEFAULT_BATCH_NO_MAX;
  const line = z.object({
    itemId: z.string().min(1, "Choose the medicine."),
    itemName: z.string(),
    batchNo: z
      .string()
      .trim()
      .min(1, `Enter the batch number, up to ${batchMax} characters.`)
      .max(batchMax, `Enter the batch number, up to ${batchMax} characters.`),
    expiryDate: z.string().min(1, "Enter the expiry date."),
    qty: positive(CLAIM_QTY_PATTERN, CLAIM_QTY_MESSAGE),
    rate: positive(CLAIM_RATE_PATTERN, CLAIM_RATE_MESSAGE),
    notes: z.string().max(lineNotesMax, `Notes can be up to ${lineNotesMax} characters.`),
  });
  return z
    .object({
      supplierId: z.string().min(1, "Choose a supplier."),
      branchId: z.string(),
      claimType: z.string().min(1, "Choose what the claim is for."),
      notes: z.string().max(notesMax, `Notes can be up to ${notesMax} characters.`),
      lines: z
        .array(line)
        .min(1, "Add at least one batch to the claim.")
        .max(maxLines, `A claim can have at most ${maxLines} lines. Split it into two claims.`),
    })
    .superRefine((v, ctx) => {
      if (limits.branchRequired && !v.branchId) ctx.addIssue({ code: "custom", path: ["branchId"], message: "Choose the branch the claim is raised from." });
      const seen = new Set<string>();
      v.lines.forEach((l, i) => {
        if (l.itemId && l.batchNo.trim() && l.expiryDate) {
          const key = `${l.itemId}|${l.batchNo.trim().toLowerCase()}|${l.expiryDate}`;
          if (seen.has(key)) ctx.addIssue({ code: "custom", path: ["lines", i, "batchNo"], message: "This medicine with the same batch and expiry is already on the claim. Add its quantity to that line instead." });
          seen.add(key);
        }
      });
    });
}

export const supplierClaimForm = supplierClaimFormFor();
export type SupplierClaimForm = z.input<typeof supplierClaimForm>;
export type SupplierClaimValues = z.output<typeof supplierClaimForm>;

const localToday = () => {
  const n = new Date();
  return `${n.getFullYear()}-${String(n.getMonth() + 1).padStart(2, "0")}-${String(n.getDate()).padStart(2, "0")}`;
};

/**
 * The credit note the supplier sent: number (1 to `noMax` characters), date (not after today, not before the claim
 * date) and the amount credited (above 0; may differ from the amount claimed).
 */
export function settleSupplierClaimFormFor(opts: { claimDate: string; noMax?: number; today?: string }) {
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
      else if (v.creditNoteDate && v.creditNoteDate < opts.claimDate) ctx.addIssue({ code: "custom", path: ["creditNoteDate"], message: "The credit note date can't be before the claim was raised." });
    });
}
export type SettleSupplierClaimForm = z.input<ReturnType<typeof settleSupplierClaimFormFor>>;

/** The refuse and cancel dialogs: a reason, 1 to `reasonMax` characters (RETURNS_CLAIM_REASON_INVALID). */
export function supplierClaimReasonFormFor(reasonMax: number = CLAIM_DEFAULT_REASON_MAX, what = "cancelling this claim") {
  return z.object({ reason: z.string().trim().min(1, `Say why you are ${what}.`).max(reasonMax, `Use at most ${reasonMax} characters.`) });
}
export type SupplierClaimReasonForm = z.input<ReturnType<typeof supplierClaimReasonFormFor>>;
