/**
 * Distributor pricing (PRC-03 margin rules, PRC-11 company-wise discounts): mirrors PricingRuleService. A rule's percent is 0 up to 99.9999 below the MRP,
 * or a mark-up of 0 up to 1000, with up to 4 decimals; a discount is above 0 up to 100 with up to 2 decimals; a discount's end date is not before its start.
 */
import { z } from "zod";

export const RULE_KINDS = ["MRP_LESS_PCT", "COST_PLUS_PCT"] as const;
export const RULE_SCOPES = ["ALL", "MANUFACTURER", "ITEM"] as const;
export const RULE_PCT_PATTERN = /^\d{1,4}(\.\d{1,4})?$/;
export const DISCOUNT_PATTERN = /^(100(\.0{1,2})?|\d{1,2}(\.\d{1,2})?)$/;

export const priceRuleForm = z
  .object({
    priceListId: z.string().min(1, "Choose the price list."),
    scopeType: z.enum(RULE_SCOPES),
    scopeId: z.string(),
    kind: z.enum(RULE_KINDS),
    pct: z.string().trim().regex(RULE_PCT_PATTERN, "Enter a percent with up to 4 decimals."),
  })
  .superRefine((v, ctx) => {
    if (v.scopeType !== "ALL" && v.scopeId === "") ctx.addIssue({ code: "custom", path: ["scopeId"], message: v.scopeType === "ITEM" ? "Choose the medicine." : "Choose the manufacturer." });
    const n = Number(v.pct);
    if (RULE_PCT_PATTERN.test(v.pct)) {
      if (v.kind === "MRP_LESS_PCT" && n >= 100) ctx.addIssue({ code: "custom", path: ["pct"], message: "Enter a percent below 100." });
      if (v.kind === "COST_PLUS_PCT" && n > 1000) ctx.addIssue({ code: "custom", path: ["pct"], message: "Enter a mark-up up to 1000." });
    }
  });
export type PriceRuleForm = z.input<typeof priceRuleForm>;

export const companyDiscountForm = z
  .object({
    manufacturerId: z.string().min(1, "Choose the manufacturer."),
    priceListId: z.string(),
    discountPct: z.string().trim().refine((v) => DISCOUNT_PATTERN.test(v) && Number(v) > 0, "Enter a discount above 0 up to 100, with up to 2 decimals."),
    validFrom: z.string().refine((v) => v === "" || /^\d{4}-\d{2}-\d{2}$/.test(v), "Pick a date."),
    validTo: z.string().refine((v) => v === "" || /^\d{4}-\d{2}-\d{2}$/.test(v), "Pick a date."),
  })
  .superRefine((v, ctx) => {
    if (v.validFrom !== "" && v.validTo !== "" && v.validTo < v.validFrom) ctx.addIssue({ code: "custom", path: ["validTo"], message: "The end date can't be before the start date." });
  });
export type CompanyDiscountForm = z.input<typeof companyDiscountForm>;
