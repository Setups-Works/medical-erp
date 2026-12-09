import { z } from "zod";

// ---------------------------------------------------------------- sales invoice list filter (POS-20, /sales/invoices)

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** The API's own words for a period the wrong way round (SALES_DATE_RANGE_INVALID). */
export const SALES_INVOICE_RANGE_MESSAGE = "The 'from' date can't be after the 'to' date.";
export const SALES_INVOICE_DATE_MESSAGE = "Pick a date.";
export const SALES_INVOICE_SEARCH_MESSAGE = "Type at least 2 letters to search.";

/** The statuses the list can be narrowed to. DRAFT is not one: the API never lists drafts. */
export const SALES_INVOICE_STATUS_FILTERS = ["ALL", "POSTED", "CANCELLED"] as const;

const day = z
  .string()
  .trim()
  .refine((v) => v === "" || ISO_DATE.test(v), SALES_INVOICE_DATE_MESSAGE);

/**
 * The sales invoice list filter: dates are blank or a yyyy-MM-dd day, `from` may not be after `to`, a search is blank or 2+
 * characters. The longest period is a server setting (meno.sales.invoice-max-range-days), so it is not repeated here: the
 * API's SALES_DATE_RANGE_INVALID message (it names the limit) is shown instead.
 */
export const salesInvoiceFilter = z
  .object({
    q: z.string().trim().refine((v) => v === "" || v.length >= 2, SALES_INVOICE_SEARCH_MESSAGE),
    status: z.enum(SALES_INVOICE_STATUS_FILTERS),
    from: day,
    to: day,
  })
  .superRefine((v, ctx) => {
    if (ISO_DATE.test(v.from) && ISO_DATE.test(v.to) && v.from > v.to) {
      ctx.addIssue({ code: "custom", path: ["from"], message: SALES_INVOICE_RANGE_MESSAGE });
    }
  });
export type SalesInvoiceFilterValues = z.input<typeof salesInvoiceFilter>;
