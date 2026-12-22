/** Asking a manager for a credit-limit override (PLT-19): mirrors CreditOverrideRequestService. */
import { z } from "zod";

export const CREDIT_ASK_NOTE_MIN = 3;
export const CREDIT_ASK_NOTE_MAX = 100;
export const CREDIT_ASK_AMOUNT_PATTERN = /^\d{1,12}(\.\d{1,2})?$/;

export const creditAskForm = z.object({
  amount: z.string().trim().regex(CREDIT_ASK_AMOUNT_PATTERN, "Enter the bill amount, up to 2 decimals.").refine((v) => /[1-9]/.test(v), "The amount must be above zero."),
  note: z.string().trim().min(CREDIT_ASK_NOTE_MIN, `Say why, in at least ${CREDIT_ASK_NOTE_MIN} characters.`).max(CREDIT_ASK_NOTE_MAX, `Use up to ${CREDIT_ASK_NOTE_MAX} characters.`),
});
