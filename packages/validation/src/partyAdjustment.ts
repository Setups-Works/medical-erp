import { z } from "zod";

/** Contra voucher (PTY-25): an amount above 0 with at most 2 decimals, and an optional note. Same rules as the API. */
export const contraForm = z.object({
  amount: z
    .string()
    .trim()
    .min(1, "Enter the amount.")
    .refine((v) => /^\d{1,13}(\.\d{1,2})?$/.test(v) && Number(v) > 0, "The amount must be above 0, with at most 2 decimals."),
  narration: z.string().trim().max(200, "The note can be up to 200 characters."),
});
export type ContraFormValues = z.output<typeof contraForm>;

/** Reversing a contra voucher or an interest note needs a reason (up to 200 characters). */
export const reverseAdjustmentForm = z.object({
  reason: z.string().trim().min(1, "Say why it is reversed.").max(200, "The reason can be up to 200 characters."),
});
export type ReverseAdjustmentFormValues = z.output<typeof reverseAdjustmentForm>;
