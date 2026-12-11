import { z } from "zod";

/** The plan catalogue (LIC-01). Mirrors the API: money stays decimal text; empty limits mean "no limit". */

const featureList = (v: string) => v.split(",").map((f) => f.trim()).filter(Boolean);
// Number() only bounds digit-checked whole numbers.
const whole = (min: number, max: number, message: string) => z.string().trim().refine((v) => /^\d{1,8}$/.test(v) && Number(v) >= min && Number(v) <= max, message);
const limit = (max: number) => z.string().trim().refine((v) => v === "" || (/^\d{1,8}$/.test(v) && Number(v) >= 1 && Number(v) <= max), "Enter 1 or more, or leave it empty for no limit.");

export const planForm = z
  .object({
    code: z.string().trim().regex(/^[A-Z][A-Z0-9_]{2,39}$/, "Use 3 to 40 capital letters, digits or underscores, starting with a letter."),
    name: z.string().trim().min(1, "Enter a name.").max(100, "Keep it under 100 characters."),
    edition: z.enum(["RETAIL", "WHOLESALE", "BOTH"]),
    maxUsers: limit(1_000_000),
    maxBranches: limit(1_000_000),
    maxDevices: limit(1_000_000),
    maxInvoicesPerMonth: limit(10_000_000),
    features: z.string().refine((v) => featureList(v).length <= 30 && featureList(v).every((f) => /^[A-Z][A-Z0-9_]{1,49}$/.test(f)), "Use up to 30 codes of capital letters, digits or underscores, separated by commas."),
    durationMonths: whole(1, 120, "Enter a duration from 1 to 120 months."),
    graceDays: whole(0, 365, "Enter grace days from 0 to 365."),
    listPrice: z.string().trim().regex(/^\d{1,10}(\.\d{1,2})?$/, "Enter a price with up to 2 decimals."),
    active: z.boolean(),
    validFrom: z.string().min(1, "Enter the date the plan starts."),
    validTo: z.string(),
  })
  .refine((v) => v.validTo === "" || v.validTo >= v.validFrom, { path: ["validTo"], message: "The end date can't be before the start date." });

export type PlanFormValues = z.infer<typeof planForm>;
export const planFeatures = featureList;
