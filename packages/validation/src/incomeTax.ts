import { z } from "zod";
import { moneyInput } from "./fields";

// ---------------------------------------------------------------- income-tax overview (ACX-10): mirrors IncomeTaxController in marunthagam-api

export const TAX_SCHEMES = ["REGULAR", "PRESUMPTIVE"] as const;
export const CHALLAN_MAX = 40;

export const taxEstimateForm = z.object({
  scheme: z.enum(TAX_SCHEMES, { message: "Choose how the business pays tax." }),
  estimatedTax: moneyInput,
  taxDeducted: z.union([z.literal(""), moneyInput]),
});
export type TaxEstimateValues = z.infer<typeof taxEstimateForm>;

export const taxPaymentForm = z.object({
  paidOn: z.string().min(1, "Choose the date it was paid."),
  amount: moneyInput.refine((v) => /[1-9]/.test(v), "Enter an amount above 0."),
  challanNo: z.string().trim().regex(/^[A-Za-z0-9/-]{0,40}$/, `Use letters, digits, / and - only, up to ${CHALLAN_MAX}.`),
});
export type TaxPaymentValues = z.infer<typeof taxPaymentForm>;
