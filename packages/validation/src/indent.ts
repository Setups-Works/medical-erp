/**
 * Chain indents (PUR-20): mirrors IndentService in marunthagam-api (quantity, notes, need-by date, reasons). The API checks every rule
 * again; the limits it sends (`GET /indents/options`) are passed in. Quantities stay strings (AGENTS.md rule 5).
 */
import { z } from "zod";

/** Quantity: above 0, below 100000, up to 3 decimals. Same rule and message as IndentService. */
export const INDENT_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
export const INDENT_QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";
export const INDENT_DEFAULT_MAX_LINES = 200;
export const INDENT_NOTES_MAX = 300;
export const INDENT_REASON_MIN = 3;
export const INDENT_REASON_MAX = 200;
/** Same rate pattern as a purchase order line (PurchaseOrderRules): 0 or more, below 1000000, up to 4 decimals. */
export const INDENT_RATE_PATTERN = /^(0|[1-9][0-9]{0,5})(\.[0-9]{1,4})?$/;
export const INDENT_RATE_MESSAGE = "Enter a rate of 0 or more and below 1000000, with up to 4 decimals.";

const hasNonZeroDigit = (v: string) => /[1-9]/.test(v);
const noControl = (v: string) => !/\p{Cc}/u.test(v);

export type IndentLimits = { maxLines?: number; branchRequired?: boolean };

/** The new / changed indent form. `today` and `maxNeededByDays` come from the page (the API holds the real limit). */
export function indentFormFor(limits: IndentLimits = {}) {
  const maxLines = limits.maxLines ?? INDENT_DEFAULT_MAX_LINES;
  const line = z.object({
    itemId: z.string().min(1, "Choose a medicine."),
    itemName: z.string().optional(),
    qty: z
      .string()
      .trim()
      .refine((v) => INDENT_QTY_PATTERN.test(v) && hasNonZeroDigit(v), INDENT_QTY_MESSAGE),
  });
  return z.object({
    branchId: limits.branchRequired ? z.string().min(1, "Choose the outlet this indent is for.") : z.string().optional(),
    neededBy: z.string().trim().optional(),
    notes: z.string().trim().max(INDENT_NOTES_MAX, `Notes can be up to ${INDENT_NOTES_MAX} characters.`).refine(noControl, "Notes can't contain line breaks.").optional(),
    source: z.enum(["MANUAL", "MIN_MAX"]),
    lines: z
      .array(line)
      .min(1, "Add at least one medicine to the indent.")
      .max(maxLines, `An indent can have at most ${maxLines} medicines.`)
      .superRefine((lines, ctx) => {
        const seen = new Set<string>();
        lines.forEach((l, i) => {
          if (l.itemId && seen.has(l.itemId)) ctx.addIssue({ code: "custom", path: [i, "itemId"], message: "This medicine is already on the indent. Change its quantity instead." });
          seen.add(l.itemId);
        });
      }),
  });
}
export type IndentForm = z.input<ReturnType<typeof indentFormFor>>;
export type IndentValues = z.output<ReturnType<typeof indentFormFor>>;

/** A reason for declining a line or cancelling an indent: 3 to 200 characters, no line breaks. */
export const indentReasonForm = z.object({
  reason: z
    .string()
    .trim()
    .min(INDENT_REASON_MIN, `Give a reason of ${INDENT_REASON_MIN} to ${INDENT_REASON_MAX} characters.`)
    .max(INDENT_REASON_MAX, `Give a reason of ${INDENT_REASON_MIN} to ${INDENT_REASON_MAX} characters.`)
    .refine(noControl, "A reason can't contain line breaks."),
});
export type IndentReasonForm = z.input<typeof indentReasonForm>;

/** Head office puts open lines on a purchase order: a supplier, a delivery branch and a rate for every medicine. */
export function indentOrderFormFor(itemIds: string[]) {
  return z.object({
    supplierId: z.string().min(1, "Choose a supplier."),
    deliveryBranchId: z.string().min(1, "Choose the branch the goods come to."),
    expectedDate: z.string().trim().optional(),
    rates: z.record(z.string(), z.string().trim()).superRefine((rates, ctx) => {
      for (const id of itemIds) {
        const v = rates[id] ?? "";
        if (!INDENT_RATE_PATTERN.test(v)) ctx.addIssue({ code: "custom", path: [id], message: INDENT_RATE_MESSAGE });
      }
    }),
  });
}
export type IndentOrderForm = { supplierId: string; deliveryBranchId: string; expectedDate?: string; rates: Record<string, string> };
