import { z } from "zod";

// ---------------------------------------------------------------- sales order (WHS-01): mirrors SalesOrderRules / SalesOrderService in marunthagam-api

/** Quantity and free quantity: below 100000, up to 3 decimals. Same pattern as SalesOrderRules. */
export const SALES_ORDER_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
export const SALES_ORDER_QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";
export const SALES_ORDER_FREE_QTY_MESSAGE = "Enter a free quantity of 0 or more and below 100000, with up to 3 decimals.";
/** Agreed rate before GST: 0 or more, below 1000000, up to 4 decimals. */
export const SALES_ORDER_RATE_PATTERN = /^(0|[1-9][0-9]{0,5})(\.[0-9]{1,4})?$/;
export const SALES_ORDER_RATE_MESSAGE = "Enter a rate of 0 or more and below 1000000, with up to 4 decimals.";
/** Line discount %: 0 to 100, up to 2 decimals. */
export const SALES_ORDER_DISCOUNT_PATTERN = /^(100(\.0{1,2})?|(0|[1-9][0-9]?)(\.[0-9]{1,2})?)$/;
export const SALES_ORDER_DISCOUNT_MESSAGE = "Enter a discount from 0 to 100 %, with up to 2 decimals.";
/** Fallbacks used until `GET /sales-orders/options` has answered; the screen passes the API's limits. */
export const SALES_ORDER_DEFAULT_MAX_LINES = 200;
export const SALES_ORDER_DEFAULT_NOTES_MAX = 500;
export const SALES_ORDER_DEFAULT_REASON_MAX = 200;

export type SalesOrderLimits = {
  maxLines?: number;
  notesMaxLength?: number;
  /** yyyy-MM-dd; the expected date may not be before it. Defaults to the browser's today when parsing. */
  today?: string;
  /** The person works at more than one branch, so the order must say which. */
  branchRequired?: boolean;
  /** The customer's maximum discount % (PRC-06), or undefined when none is set. */
  maxDiscountPct?: string;
};

const localToday = () => {
  const n = new Date();
  return `${n.getFullYear()}-${String(n.getMonth() + 1).padStart(2, "0")}-${String(n.getDate()).padStart(2, "0")}`;
};

/** Text-level check only: the digits say it is not zero; no arithmetic on a quantity happens here. */
const hasNonZeroDigit = (v: string) => /[1-9]/.test(v);

/** Builds the new sales order form schema with the API's own limits (options) and the customer's discount cap. */
export function salesOrderFormFor(limits: SalesOrderLimits = {}) {
  const maxLines = limits.maxLines ?? SALES_ORDER_DEFAULT_MAX_LINES;
  const notesMax = limits.notesMaxLength ?? SALES_ORDER_DEFAULT_NOTES_MAX;
  const line = z.object({
    itemId: z.string().min(1, "Choose a medicine."),
    itemName: z.string(),
    qty: z
      .string()
      .trim()
      .refine((v) => SALES_ORDER_QTY_PATTERN.test(v) && hasNonZeroDigit(v), SALES_ORDER_QTY_MESSAGE),
    freeQty: z
      .string()
      .trim()
      .refine((v) => v === "" || SALES_ORDER_QTY_PATTERN.test(v), SALES_ORDER_FREE_QTY_MESSAGE),
    rate: z
      .string()
      .trim()
      .refine((v) => SALES_ORDER_RATE_PATTERN.test(v), SALES_ORDER_RATE_MESSAGE),
    discountPct: z
      .string()
      .trim()
      .refine((v) => v === "" || SALES_ORDER_DISCOUNT_PATTERN.test(v), SALES_ORDER_DISCOUNT_MESSAGE),
  });
  return z
    .object({
      customerId: z.string().min(1, "Choose a customer."),
      branchId: z.string(),
      source: z.string().min(1, "Choose how the order came in."),
      expectedDate: z.string(),
      notes: z.string().max(notesMax, `Notes can be at most ${notesMax} characters.`),
      lines: z
        .array(line)
        .min(1, "Add at least one medicine to the order.")
        .max(maxLines, `An order can have at most ${maxLines} medicines. Split it into two orders.`),
    })
    .superRefine((v, ctx) => {
      if (v.expectedDate && v.expectedDate < (limits.today ?? localToday())) {
        ctx.addIssue({ code: "custom", path: ["expectedDate"], message: "The expected date can't be before the order date." });
      }
      if (limits.branchRequired && !v.branchId) ctx.addIssue({ code: "custom", path: ["branchId"], message: "Choose the branch this order is for." });
      const seen = new Set<string>();
      v.lines.forEach((l, i) => {
        if (!l.itemId) return;
        if (seen.has(l.itemId)) ctx.addIssue({ code: "custom", path: ["lines", i, "itemId"], message: "This medicine is already on the order. Change its quantity instead." });
        seen.add(l.itemId);
        // The cap compares as numbers only after both pass their pattern: a plain Number() on a 2-decimal percentage is exact enough for an inequality.
        if (limits.maxDiscountPct && l.discountPct && SALES_ORDER_DISCOUNT_PATTERN.test(l.discountPct) && Number(l.discountPct) > Number(limits.maxDiscountPct)) {
          ctx.addIssue({ code: "custom", path: ["lines", i, "discountPct"], message: `This customer's discount can't go above ${limits.maxDiscountPct} %.` });
        }
      });
    });
}

export const salesOrderForm = salesOrderFormFor();
export type SalesOrderForm = z.input<typeof salesOrderForm>;
export type SalesOrderValues = z.output<typeof salesOrderForm>;

/** The cancel dialog: a reason, 1 to `reasonMax` characters (SALES_ORDER_REASON_INVALID). */
export function cancelSalesOrderFormFor(reasonMax: number = SALES_ORDER_DEFAULT_REASON_MAX) {
  return z.object({ reason: z.string().trim().min(1, "Say why you are cancelling this order.").max(reasonMax, `Use at most ${reasonMax} characters.`) });
}
export const cancelSalesOrderForm = cancelSalesOrderFormFor();
export type CancelSalesOrderForm = z.input<typeof cancelSalesOrderForm>;
