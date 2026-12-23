import { z } from "zod";

const text = (max: number, label: string) => z.string().trim().min(1, `Enter the ${label}.`).max(max, `At most ${max} characters.`);
const decimal = (label: string) => z.string().trim().regex(/^\d{1,13}(\.\d{1,4})?$/, `Enter the ${label} as a number.`);
const positive = (label: string) => decimal(label).refine((v) => /[1-9]/.test(v), `The ${label} must be above zero.`);
const date = z.string().regex(/^\d{4}-\d{2}-\d{2}$/, "Choose a date.");
const choice = z.string().min(1, "Choose one.");

export const taxSectionForm = z.object({ kind: choice, code: text(20, "code"), name: text(120, "name"), ratePct: positive("rate"), threshold: decimal("threshold"), effectiveFrom: date });
export const taxDeductionForm = z.object({ sectionId: choice, ledgerId: choice, date, amount: positive("amount") });
export const fixedAssetForm = z.object({ name: text(120, "name"), assetClass: choice, purchaseDate: date, cost: positive("cost"), salvage: decimal("salvage value"), method: choice, ratePct: positive("rate"), paidFrom: choice });
export const loanForm = z.object({ lender: text(120, "lender"), loanDate: date, principal: positive("amount"), annualRatePct: decimal("yearly rate"), months: z.string().regex(/^([1-9]\d?|[12]\d\d|3[0-5]\d|360)$/, "1 to 360 months."), secured: choice, account: choice });
