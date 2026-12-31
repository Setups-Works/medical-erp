import { z } from "zod";
import { dispatchForm } from "./wholesaleInvoice";

// ---------------------------------------------------------------- sales invoice list filter (POS-20, /sales/invoices)

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** The API's own words for a period the wrong way round (SALES_DATE_RANGE_INVALID). */
export const SALES_INVOICE_RANGE_MESSAGE = "The 'from' date can't be after the 'to' date.";
export const SALES_INVOICE_DATE_MESSAGE = "Pick a date.";
export const SALES_INVOICE_SEARCH_MESSAGE = "Type at least 2 letters to search.";

/** The statuses the list can be narrowed to. ALL leaves drafts out; they are listed only when asked for. */
export const SALES_INVOICE_STATUS_FILTERS = ["ALL", "POSTED", "CANCELLED", "DRAFT"] as const;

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

const decimalQty = z.string().trim().refine((v) => /^\d{1,9}(\.\d{1,3})?$/.test(v) && Number(v) > 0,
  "Enter quantity with up to 3 decimals.");
const freeQty = z.string().trim().refine((v) => v === "" || /^\d{1,9}(\.\d{1,3})?$/.test(v), "Enter the free quantity with up to 3 decimals, or leave it blank.");
const percent = z.string().trim().refine((v) => v === "" || (/^\d{1,3}(\.\d{1,2})?$/.test(v) && Number(v) <= 100),
  "Enter a percentage from 0 to 100, with up to 2 decimals.");
const amount = z.string().trim().refine((v) => v === "" || /^\d{1,9}(\.\d{1,2})?$/.test(v),
  "Enter an amount with up to 2 decimals.");

export const salesInvoiceCreateLine = z.object({
  itemId: z.string().uuid("Choose a medicine."),
  batchId: z.string().uuid("Choose a batch."),
  qty: decimalQty,
  discountPct: percent,
  cashDiscountPct: percent,
  specialDiscountPct: percent,
  /** Goods given free with the line: they leave the same batch and cost nothing. */
  freeQty: freeQty.optional(),
  replacement: z.boolean().optional(),
});

export const salesInvoiceCreate = z.object({
  partyId: z.string().trim(),
  branchId: z.string().uuid("Choose a branch."),
  pharmacistId: z.string().uuid("Choose the pharmacist on duty."),
  saleType: z.enum(["RETAIL", "WHOLESALE"]),
  paymentMode: z.string().trim().max(50),
  printTemplate: z.enum(["THERMAL_2", "THERMAL_3", "A4", "A5"]),
  compositionScheme: z.boolean(),
  tcsPct: percent,
  tcsAmount: amount,
  tdsPct: percent,
  tdsAmount: amount,
  lines: z.array(salesInvoiceCreateLine).min(1, "Add at least one line."),
  /** DOC-06: additional charges by kind code (freight, insurance, packing, other); empty means none. */
  charges: z.record(z.string(), amount).optional(),
  dispatch: dispatchForm.optional(),
});

/** An invoice to a retailer: there is always a buyer. */
export const wholesaleInvoiceCreate = salesInvoiceCreate.extend({ partyId: z.string().uuid("Choose the retailer.") });
export type SalesInvoiceCreateValues = z.infer<typeof salesInvoiceCreate>;
