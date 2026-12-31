/**
 * Customer credit limit page (PTY-07): mirrors CreditController / CreditTermsService / CreditOverrideService in marunthagam-api
 * (same patterns, same messages). The limit and the bill value stay strings (no arithmetic in the browser). The bounds
 * are the API's configuration (meno.credit.*, defaults below); the API is the one that decides. These rules are the
 * builder's; Prakalya to confirm.
 */
import { z } from "zod";

/** Up to 12 digits and 2 decimals, the shape of every money field. */
export const CREDIT_MONEY_PATTERN = /^\d{1,12}(\.\d{1,2})?$/;
export const CREDIT_LIMIT_MESSAGE = "Enter a credit limit with up to 2 decimals, or leave it empty.";
export const CREDIT_DAYS_MAX = 365;
export const CREDIT_DAYS_MESSAGE = `Enter credit days from 0 to ${CREDIT_DAYS_MAX}.`;
export const CREDIT_REASON_MESSAGE = "Give a reason of 3 to 200 characters.";
export const CREDIT_REASON_MAX = 200;
export const CREDIT_OVERRIDE_AMOUNT_MESSAGE = "Enter the bill value you allow, above 0, with up to 2 decimals.";
export const CREDIT_OVERRIDE_UNTIL_MESSAGE = "Choose a time in the future.";

const reason = z.string().trim().min(3, CREDIT_REASON_MESSAGE).max(CREDIT_REASON_MAX, CREDIT_REASON_MESSAGE);

export const CREDIT_OPEN_BILLS_MAX = 1000;
export const CREDIT_BILL_AGE_MAX = 3660;
export const CREDIT_OPEN_BILLS_MESSAGE = `Enter the most open bills from 1 to ${CREDIT_OPEN_BILLS_MAX}, or leave it empty.`;
export const CREDIT_BILL_AGE_MESSAGE = `Enter the oldest bill age from 1 to ${CREDIT_BILL_AGE_MAX} days, or leave it empty.`;

/** A whole number from 1 to max, or empty for "not checked". */
function optionalWhole(max: number, message: string) {
  return z
    .string()
    .trim()
    .refine((v) => v === "" || (/^[1-9]\d{0,3}$/.test(v) && Number(v) <= max), message)
    .default("");
}

/** Set the limit and days. Both may be left empty: no limit / no credit days. Every change needs a reason. */
export const creditTermsForm = z.object({
  creditLimit: z
    .string()
    .trim()
    .refine((v) => v === "" || CREDIT_MONEY_PATTERN.test(v), CREDIT_LIMIT_MESSAGE),
  creditDays: z
    .string()
    .trim()
    .refine((v) => v === "" || (/^\d{1,3}$/.test(v) && Number(v) <= CREDIT_DAYS_MAX), CREDIT_DAYS_MESSAGE),
  maxOpenBills: optionalWhole(CREDIT_OPEN_BILLS_MAX, CREDIT_OPEN_BILLS_MESSAGE),
  maxBillAgeDays: optionalWhole(CREDIT_BILL_AGE_MAX, CREDIT_BILL_AGE_MESSAGE),
  reason,
});
export type CreditTermsForm = z.input<typeof creditTermsForm>;
export type CreditTermsValues = z.output<typeof creditTermsForm>;

/** Text-level sign check only: "0", "0.00" are not above 0. */
const isPositive = (v: string) => /[1-9]/.test(v);

/** An override: one bill of up to `amount` rupees, valid for `hours` hours (a list the screen offers), with a reason. */
export const creditOverrideForm = z.object({
  amount: z
    .string()
    .trim()
    .refine((v) => CREDIT_MONEY_PATTERN.test(v) && isPositive(v), CREDIT_OVERRIDE_AMOUNT_MESSAGE),
  hours: z.string().regex(/^\d{1,3}$/, CREDIT_OVERRIDE_UNTIL_MESSAGE),
  reason,
});
export type CreditOverrideForm = z.input<typeof creditOverrideForm>;
export type CreditOverrideValues = z.output<typeof creditOverrideForm>;
