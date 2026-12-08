import { z } from "zod";

// ---------------------------------------------------------------- sales credit notes filter (RET-02, /sales/credit-notes)

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** The API's own words for a period the wrong way round (RETURNS_CREDIT_NOTE_DATE_RANGE_INVALID). */
export const SALES_CREDIT_NOTE_RANGE_MESSAGE = "The 'from' date can't be after the 'to' date.";
export const SALES_CREDIT_NOTE_DATE_MESSAGE = "Pick a date.";
export const SALES_CREDIT_NOTE_SEARCH_MESSAGE = "Type at least 2 letters to search.";

const day = z
  .string()
  .trim()
  .refine((v) => v === "" || ISO_DATE.test(v), SALES_CREDIT_NOTE_DATE_MESSAGE);

/**
 * The credit notes filter: dates are blank or a yyyy-MM-dd day, `from` may not be after `to`, a search is blank or 2+
 * characters. `status` and `settleMode` are plain text on purpose: the lists come from GET /sales-credit-notes/options, so
 * they are not repeated here (the API refuses an unknown one).
 */
export const salesCreditNoteFilter = z
  .object({
    q: z.string().trim().refine((v) => v === "" || v.length >= 2, SALES_CREDIT_NOTE_SEARCH_MESSAGE),
    status: z.string().trim(),
    settleMode: z.string().trim(),
    from: day,
    to: day,
  })
  .superRefine((v, ctx) => {
    if (ISO_DATE.test(v.from) && ISO_DATE.test(v.to) && v.from > v.to) {
      ctx.addIssue({ code: "custom", path: ["from"], message: SALES_CREDIT_NOTE_RANGE_MESSAGE });
    }
  });
export type SalesCreditNoteFilterValues = z.input<typeof salesCreditNoteFilter>;
