/**
 * Draft purchase return (RET-03): mirrors PurchaseReturnRules / PurchaseReturnDraftService in marunthagam-api. A draft is a
 * record only. Quantities and rates stay strings (AGENTS.md rule 5). Limits come from `GET /purchase-returns/options`.
 */
import { z } from "zod";

export const RETURN_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
export const RETURN_QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";
export const RETURN_RATE_PATTERN = /^(0|[1-9][0-9]{0,5})(\.[0-9]{1,4})?$/;
export const RETURN_RATE_MESSAGE = "Enter a rate above 0 and below 1000000, with up to 4 decimals.";

export type PurchaseReturnLimits = { maxLines?: number; notesMaxLength?: number; branchRequired?: boolean };

const positive = (pattern: RegExp, message: string) =>
  z
    .string()
    .trim()
    .refine((v) => pattern.test(v) && /[1-9]/.test(v), message);

export function purchaseReturnFormFor(limits: PurchaseReturnLimits = {}) {
  const maxLines = limits.maxLines ?? 200;
  const notesMax = limits.notesMaxLength ?? 500;
  const line = z.object({
    batchId: z.string().min(1, "Choose the batch."),
    itemName: z.string(),
    batchNo: z.string(),
    onHand: z.string(),
    qty: positive(RETURN_QTY_PATTERN, RETURN_QTY_MESSAGE),
    rate: positive(RETURN_RATE_PATTERN, RETURN_RATE_MESSAGE),
  });
  return z
    .object({
      supplierId: z.string().min(1, "Choose a supplier."),
      branchId: z.string(),
      reason: z.string().min(1, "Choose a reason."),
      notes: z.string().max(notesMax, `Notes can be up to ${notesMax} characters.`),
      lines: z
        .array(line)
        .min(1, "Add at least one batch to the return.")
        .max(maxLines, `A return can have at most ${maxLines} lines. Split it into two returns.`),
    })
    .superRefine((v, ctx) => {
      if (limits.branchRequired && !v.branchId) ctx.addIssue({ code: "custom", path: ["branchId"], message: "Choose the branch the goods are returned from." });
      v.lines.forEach((l, i) => {
        // Number() only to compare two short quantities (at most 5 + 3 digits, exact); it is never sent or summed.
        if (RETURN_QTY_PATTERN.test(l.qty) && Number(l.qty) > Number(l.onHand)) ctx.addIssue({ code: "custom", path: ["lines", i, "qty"], message: `Batch ${l.batchNo} has only ${l.onHand} in stock.` });
      });
    });
}

export type PurchaseReturnForm = z.input<ReturnType<typeof purchaseReturnFormFor>>;
export type PurchaseReturnValues = z.output<ReturnType<typeof purchaseReturnFormFor>>;
