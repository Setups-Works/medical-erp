/**
 * Quotation (POS-19): mirrors QuotationService in marunthagam-api. A line has a medicine and a quantity above 0 (up to 4 decimals) with an
 * optional discount of 0 to 100 percent; a quotation has 1 to the API's limit of lines, an optional customer name (up to 200), notes (up to 300),
 * and a valid-until date from today up to the API's limit of days ahead; a cancel reason is 3 to 200 characters.
 */
import { z } from "zod";

export const QUOTE_QTY_PATTERN = /^(?!0+(\.0+)?$)[0-9]{1,6}(\.[0-9]{1,4})?$/;
export const QUOTE_DISCOUNT_PATTERN = /^(100(\.0{1,2})?|[0-9]{1,2}(\.[0-9]{1,2})?)$/;
const noControl = (v: string) => !/\p{Cc}/u.test(v);

export const quotationLineForm = z.object({
  itemId: z.string().min(1, "Choose the medicine."),
  qty: z.string().trim().regex(QUOTE_QTY_PATTERN, "Enter a quantity above 0 with up to 4 decimals."),
  discountPct: z.string().trim().refine((v) => v === "" || QUOTE_DISCOUNT_PATTERN.test(v), "Enter 0 to 100, with up to 2 decimals."),
});
export type QuotationLineForm = z.input<typeof quotationLineForm>;

export function newQuotationFormFor(today: string, maxDays = 90, maxLines = 100) {
  const limit = new Date(`${today}T00:00:00Z`);
  limit.setUTCDate(limit.getUTCDate() + maxDays);
  const last = limit.toISOString().slice(0, 10);
  return z.object({
    branchId: z.string().min(1, "Choose the branch."),
    customerName: z.string().trim().max(200, "Use up to 200 characters.").refine(noControl, "Use one line."),
    notes: z.string().trim().max(300, "Notes can be up to 300 characters.").refine(noControl, "Notes can't contain line breaks."),
    validUntil: z.string().refine((v) => v === "" || (/^\d{4}-\d{2}-\d{2}$/.test(v) && v >= today && v <= last), `Pick a date from today up to ${maxDays} days ahead, or leave it empty.`),
    billDiscountPct: z.string().trim().refine((v) => v === "" || QUOTE_DISCOUNT_PATTERN.test(v), "Enter 0 to 100, with up to 2 decimals."),
    lines: z.array(quotationLineForm).min(1, "Add at least one medicine.").max(maxLines, `A quotation can have up to ${maxLines} lines.`),
  });
}
export type NewQuotationForm = z.input<ReturnType<typeof newQuotationFormFor>>;

export const cancelQuotationForm = z.object({
  reason: z.string().trim().min(3, "Give a reason of 3 to 200 characters.").max(200, "Give a reason of 3 to 200 characters.").refine(noControl, "A reason can't contain line breaks."),
});
