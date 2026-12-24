/**
 * Supplier price list (PTY-11): mirrors SupplierPriceController / SupplierPriceService in marunthagam-api and the
 * supplier_item_rate constraints (V202612031400). The rate is the purchase rate (PTR) before GST; it stays a string
 * (AGENTS.md rule 5): above 0, up to 10 whole digits and 4 decimals. These shape rules are this task's own; Prakalya to
 * confirm.
 */
import { z } from "zod";

/** Same pattern and message as SupplierPriceService in marunthagam-api. */
export const AGREED_RATE_PATTERN = /^(0|[1-9][0-9]{0,9})(\.[0-9]{1,4})?$/;
export const AGREED_RATE_MESSAGE = "Enter a rate above 0, with up to 4 decimals.";

/** Text-level sign check only: no arithmetic on money happens in the browser. */
const isPositive = (v: string) => /[1-9]/.test(v);

export const agreedRateForm = z.object({
  itemId: z.string().min(1, "Choose a medicine."),
  agreedRate: z
    .string()
    .trim()
    .refine((v) => AGREED_RATE_PATTERN.test(v) && isPositive(v), AGREED_RATE_MESSAGE),
});
export type AgreedRateForm = z.input<typeof agreedRateForm>;
export type AgreedRateValues = z.output<typeof agreedRateForm>;

// ---------------------------------------------------------------- purchase order (PUR-01): mirrors PurchaseOrderRules / PurchaseOrderService in marunthagam-api

/** Quantity: above 0, below 100000, up to 3 decimals. Same pattern and message as PurchaseOrderRules. */
export const ORDER_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
export const ORDER_QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";
/** Expected rate (PTR before GST): 0 or more, below 1000000, up to 4 decimals. */
export const ORDER_RATE_PATTERN = /^(0|[1-9][0-9]{0,5})(\.[0-9]{1,4})?$/;
export const ORDER_RATE_MESSAGE = "Enter a rate of 0 or more and below 1000000, with up to 4 decimals.";
/** Fallbacks used until `GET /purchase-orders/options` has answered; the screen passes the API's limits. */
export const ORDER_DEFAULT_MAX_LINES = 200;
export const ORDER_DEFAULT_NOTES_MAX = 500;
export const ORDER_DEFAULT_REASON_MAX = 200;

export type PurchaseOrderLimits = {
  maxLines?: number;
  notesMaxLength?: number;
  /** yyyy-MM-dd; the expected date may not be before it. Defaults to the browser's today when parsing. */
  today?: string;
  /** The person works at more than one branch, so the order must say which. */
  branchRequired?: boolean;
};

const localToday = () => {
  const n = new Date();
  return `${n.getFullYear()}-${String(n.getMonth() + 1).padStart(2, "0")}-${String(n.getDate()).padStart(2, "0")}`;
};

/** Text-level check only: the digits say it is not zero; no arithmetic on a quantity happens here. */
const hasNonZeroDigit = (v: string) => /[1-9]/.test(v);

/** Builds the new purchase order form schema with the API's own limits (options). */
export function purchaseOrderFormFor(limits: PurchaseOrderLimits = {}) {
  const maxLines = limits.maxLines ?? ORDER_DEFAULT_MAX_LINES;
  const notesMax = limits.notesMaxLength ?? ORDER_DEFAULT_NOTES_MAX;
  const line = z.object({
    itemId: z.string().min(1, "Choose a medicine."),
    itemName: z.string(),
    qty: z
      .string()
      .trim()
      .refine((v) => ORDER_QTY_PATTERN.test(v) && hasNonZeroDigit(v), ORDER_QTY_MESSAGE),
    rate: z
      .string()
      .trim()
      .refine((v) => ORDER_RATE_PATTERN.test(v), ORDER_RATE_MESSAGE),
  });
  return z
    .object({
      supplierId: z.string().min(1, "Choose a supplier."),
      branchId: z.string(),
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
      });
    });
}

export const purchaseOrderForm = purchaseOrderFormFor();
export type PurchaseOrderForm = z.input<typeof purchaseOrderForm>;
export type PurchaseOrderValues = z.output<typeof purchaseOrderForm>;

/** The cancel dialog: a reason, 1 to `reasonMax` characters (PURCHASE_ORDER_REASON_INVALID). */
export function cancelOrderFormFor(reasonMax: number = ORDER_DEFAULT_REASON_MAX) {
  return z.object({ reason: z.string().trim().min(1, "Say why you are cancelling this order.").max(reasonMax, `Use at most ${reasonMax} characters.`) });
}
export const cancelOrderForm = cancelOrderFormFor();
export type CancelOrderForm = z.input<typeof cancelOrderForm>;

// ---------------------------------------------------------------- purchase price analysis (PUR-09, PUR-15)
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

export const purchasePriceAnalysisFilter = z
  .object({
    q: z.string().trim(),
    supplierId: z.string().trim(),
    from: z.string().trim().refine((v) => v === "" || ISO_DATE.test(v), "Pick a date."),
    to: z.string().trim().refine((v) => v === "" || ISO_DATE.test(v), "Pick a date."),
  })
  .superRefine((v, ctx) => {
    if (ISO_DATE.test(v.from) && ISO_DATE.test(v.to) && v.from > v.to) {
      ctx.addIssue({ code: "custom", path: ["from"], message: "The from date can't be after the to date." });
    }
  });
export type PurchasePriceAnalysisFilterValues = z.input<typeof purchasePriceAnalysisFilter>;
