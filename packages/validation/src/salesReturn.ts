import { z } from "zod";

// ---------------------------------------------------------------- sales returns history filter (RET-01, /sales/returns)

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** The API's own words for a period the wrong way round (RETURNS_SALES_DATE_RANGE_INVALID). */
export const SALES_RETURN_RANGE_MESSAGE = "The 'from' date can't be after the 'to' date.";
export const SALES_RETURN_DATE_MESSAGE = "Pick a date.";
export const SALES_RETURN_SEARCH_MESSAGE = "Type at least 2 letters to search.";

const day = z
  .string()
  .trim()
  .refine((v) => v === "" || ISO_DATE.test(v), SALES_RETURN_DATE_MESSAGE);

/**
 * The sales returns filter: dates are blank or a yyyy-MM-dd day, `from` may not be after `to`, a search is blank or 2+
 * characters. `status` and `reason` are plain text on purpose: the lists come from GET /sales-returns/options, so they are
 * not repeated here (the API refuses an unknown one).
 */
export const salesReturnFilter = z
  .object({
    q: z.string().trim().refine((v) => v === "" || v.length >= 2, SALES_RETURN_SEARCH_MESSAGE),
    status: z.string().trim(),
    reason: z.string().trim(),
    from: day,
    to: day,
  })
  .superRefine((v, ctx) => {
    if (ISO_DATE.test(v.from) && ISO_DATE.test(v.to) && v.from > v.to) {
      ctx.addIssue({ code: "custom", path: ["from"], message: SALES_RETURN_RANGE_MESSAGE });
    }
  });
export type SalesReturnFilterValues = z.input<typeof salesReturnFilter>;

// ---------------------------------------------------------------- new sales return, a draft against a posted invoice (RET-01, /sales/returns/new)

/** Mirrors SalesReturnRules.QTY_PATTERN / QTY_MESSAGE in marunthagam-api: above 0, below 100000, up to 4 decimals. */
export const SALES_RETURN_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,4})?$/;
export const SALES_RETURN_QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 4 decimals.";
export const SALES_RETURN_REASON_MESSAGE = "Choose a reason from the list.";
export const SALES_RETURN_LINES_MESSAGE = "Add at least one line to the return.";

export type SalesReturnLimits = { maxLines?: number; notesMaxLength?: number };

/** True for blank and for any zero ("0", "0.0000"): a line left alone is simply not returned. */
export const isUnreturned = (qty: string): boolean => qty.trim() === "" || (SALES_RETURN_QTY_PATTERN.test(qty.trim()) && !/[1-9]/.test(qty));

/**
 * The form holds every line of the invoice; a blank or 0 quantity means "not returned" and is left out of the request.
 * Returned lines must be a quantity above 0, up to 4 decimals and no more than is still returnable. At least one line
 * and at most `maxLines` (from GET /sales-returns/options). The restock state is a plain string: the list comes from the
 * API and the API refuses an unknown one. Quantities stay strings (AGENTS.md rule 5).
 */
export function salesReturnFormFor(limits: SalesReturnLimits = {}) {
  const maxLines = limits.maxLines ?? 200;
  const notesMax = limits.notesMaxLength ?? 500;
  const line = z.object({
    salesLineId: z.string().min(1, "Choose the invoice line."),
    itemName: z.string(),
    batchNo: z.string(),
    returnableQty: z.string(),
    qty: z.string().trim(),
    restockState: z.string().min(1, "Choose what happens to the stock."),
  });
  return z
    .object({
      salesInvoiceId: z.string().min(1, "Choose the invoice to return."),
      reasonCode: z.string().min(1, SALES_RETURN_REASON_MESSAGE),
      notes: z.string().max(notesMax, `Notes can be up to ${notesMax} characters.`),
      lines: z.array(line),
    })
    .superRefine((v, ctx) => {
      let returned = 0;
      v.lines.forEach((l, i) => {
        if (l.qty === "") return;
        // A badly typed quantity counts as a returned line so the person sees one problem, not two.
        if (!SALES_RETURN_QTY_PATTERN.test(l.qty)) {
          returned += 1;
          return void ctx.addIssue({ code: "custom", path: ["lines", i, "qty"], message: SALES_RETURN_QTY_MESSAGE });
        }
        if (isUnreturned(l.qty)) return;
        returned += 1;
        // Number() only to compare two short quantities (at most 5 + 4 digits, exact); it is never sent or summed.
        if (Number(l.qty) > Number(l.returnableQty)) {
          const left = Number(l.returnableQty);
          ctx.addIssue({ code: "custom", path: ["lines", i, "qty"], message: left > 0 ? `Only ${left} can still be returned.` : "Nothing is left to return on this line." });
        }
      });
      if (returned === 0) ctx.addIssue({ code: "custom", path: ["lines"], message: SALES_RETURN_LINES_MESSAGE });
      if (returned > maxLines) ctx.addIssue({ code: "custom", path: ["lines"], message: `A return can have at most ${maxLines} lines. Split it into two returns.` });
    });
}

export type SalesReturnForm = z.input<ReturnType<typeof salesReturnFormFor>>;
export type SalesReturnValues = z.output<ReturnType<typeof salesReturnFormFor>>;
