import { z } from "zod";

// ---------------------------------------------------------------- online ordering (MKT-03): mirrors the trade module in marunthagam-api

export const TRADE_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
export const TRADE_QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";
export const TRADE_ORDER_NOTES_MAX = 400;
export const TRADE_REASON_MAX = 200;
/** Letters and digits of an invite code, without the dashes. */
const CODE_LENGTH = 12;

export const isTradeQty = (v: string) => TRADE_QTY_PATTERN.test(v.trim()) && /[1-9]/.test(v);

/** The retailer enters the distributor's code. */
export const joinDistributorForm = z.object({
  code: z
    .string()
    .trim()
    .max(30, "Check the code.")
    .refine((v) => v.replace(/[^A-Za-z0-9]/g, "").length === CODE_LENGTH, `Enter the ${CODE_LENGTH} letters and numbers of the code.`),
  supplierId: z.string().min(1, "Choose which of your suppliers this is."),
});
export type JoinDistributorValues = z.infer<typeof joinDistributorForm>;

/** The distributor invites one of its customers. */
export const inviteRetailerForm = z.object({
  customerId: z.string().min(1, "Choose a customer."),
  branchId: z.string().min(1, "Choose the branch that takes the orders."),
  showStockQty: z.boolean(),
});
export type InviteRetailerValues = z.infer<typeof inviteRetailerForm>;

export const distributorOrderForm = z.object({
  branchId: z.string().min(1, "Choose the branch this order is for."),
  expectedDate: z.string(),
  notes: z.string().trim().max(TRADE_ORDER_NOTES_MAX, `Use up to ${TRADE_ORDER_NOTES_MAX} characters.`),
  lines: z.array(z.object({ distributorItemId: z.string().min(1), qty: z.string().refine(isTradeQty, TRADE_QTY_MESSAGE) })).min(1, "Add at least one medicine to the order."),
});
export type DistributorOrderValues = z.infer<typeof distributorOrderForm>;

export const withdrawOrderForm = z.object({
  reason: z.string().trim().min(1, "Say why.").max(TRADE_REASON_MAX, `Use up to ${TRADE_REASON_MAX} characters.`),
});
export type WithdrawOrderValues = z.infer<typeof withdrawOrderForm>;
