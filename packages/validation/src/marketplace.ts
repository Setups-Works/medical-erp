import { z } from "zod";
import { TRADE_ORDER_NOTES_MAX, TRADE_QTY_MESSAGE, isTradeQty } from "./trade";

// ---------------------------------------------------------------- distributor marketplace (PUR-18): mirrors SupplierOfferService and MarketplaceService in marunthagam-api

const RATE = /^(0|[1-9][0-9]{0,5})(\.[0-9]{1,4})?$/;
const PERCENT = /^\d{1,3}(\.\d{1,2})?$/;
const STOCK = /^\d{1,9}(\.\d{1,3})?$/;
const positive = (v: string) => /[1-9]/.test(v);
const optionalText = (max: number) => z.string().trim().max(max, `Use up to ${max} characters.`);

/** One line of a distributor's price list. Blank means the list doesn't say. */
export const supplierOfferLine = z
  .object({
    code: optionalText(60),
    name: z.string().trim().min(1, "No medicine name").max(250, "The name is too long"),
    packLabel: optionalText(60),
    manufacturer: optionalText(200),
    rate: z.string().refine((v) => RATE.test(v) && positive(v), "Rate isn't a number above 0"),
    discountPct: z.string().refine((v) => v === "" || (PERCENT.test(v) && Number(v) <= 100), "Discount isn't 0 to 100"),
    schemeBuy: z.string().refine((v) => v === "" || isTradeQty(v), "Scheme isn't like 10+1"),
    schemeFree: z.string().refine((v) => v === "" || isTradeQty(v), "Scheme isn't like 10+1"),
    stockQty: z.string().refine((v) => v === "" || STOCK.test(v), "Stock isn't a number"),
  })
  .refine((l) => (l.schemeBuy === "") === (l.schemeFree === ""), { message: "Scheme isn't like 10+1", path: ["schemeBuy"] });
export type SupplierOfferLineValues = z.infer<typeof supplierOfferLine>;

export const supplierOfferListForm = z
  .object({
    supplierId: z.string().min(1, "Choose whose price list this is."),
    asOf: z.string().min(1, "Enter the date of the price list."),
    validTo: z.string(),
  })
  .refine((v) => v.validTo === "" || v.validTo >= v.asOf, { message: "This can't be before the date of the list.", path: ["validTo"] });
export type SupplierOfferListValues = z.infer<typeof supplierOfferListForm>;

export const marketplaceOrderForm = z.object({
  branchId: z.string().min(1, "Choose the branch this order is for."),
  expectedDate: z.string(),
  notes: z.string().trim().max(TRADE_ORDER_NOTES_MAX, `Use up to ${TRADE_ORDER_NOTES_MAX} characters.`),
  lines: z
    .array(z.object({ itemId: z.string().min(1), qty: z.string().refine(isTradeQty, TRADE_QTY_MESSAGE), offerKey: z.string().min(1, "Choose a distributor for every medicine.") }))
    .min(1, "Add at least one medicine to the order."),
});
export type MarketplaceOrderValues = z.infer<typeof marketplaceOrderForm>;
