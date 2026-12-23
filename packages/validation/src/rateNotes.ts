/**
 * Rate-difference notes (ACC-15): mirrors RateNoteService. One line per GST rate of the invoice with the price difference (above 0, up to 2 decimals, not above what is left at that
 * rate); a reason up to 200 characters; a credit note to a customer needs a settlement. The tax is worked out by the server at the invoice's own rate.
 */
import { z } from "zod";

export const RATE_NOTE_REASON_MAX = 200;
export const RATE_AMOUNT_PATTERN = /^\d{1,13}(\.\d{1,2})?$/;

export const rateNoteForm = z.object({
  side: z.enum(["SALE", "PURCHASE"]),
  invoiceId: z.string().min(1, "Choose the invoice."),
  notes: z.string().trim().min(1, "Say what the difference is for.").max(RATE_NOTE_REASON_MAX, `Use up to ${RATE_NOTE_REASON_MAX} characters.`),
  settleMode: z.string(),
  lines: z.array(z.object({ gstRate: z.string(), taxable: z.string().trim() })).min(1),
});
export type RateNoteForm = z.input<typeof rateNoteForm>;

/** Whether an amount line is valid against the room left at its rate (all decimal text). */
export function rateAmountProblem(amount: string, room: string): string | undefined {
  if (!RATE_AMOUNT_PATTERN.test(amount) || Number(amount) <= 0) return "Enter an amount above 0, up to 2 decimals.";
  const cents = (v: string) => { const [r = "0", p = ""] = v.split("."); return BigInt(r) * 100n + BigInt((p + "00").slice(0, 2)); };
  if (cents(amount) > cents(room)) return `Only ${room} is left to adjust at this rate.`;
  return undefined;
}

/** The tax of an amount at a rate, in paise, half up (preview only: the server computes the real figure). amount and rate are decimal text. */
export function previewTaxPaise(amount: string, rate: string): bigint {
  const cents = (v: string) => { const [r = "0", p = ""] = v.split("."); return BigInt(r) * 100n + BigInt((p + "00").slice(0, 2)); };
  const ratePoints = (v: string) => { const [r = "0", p = ""] = v.split("."); return BigInt(r) * 10000n + BigInt((p + "0000").slice(0, 4)); };
  return (cents(amount) * ratePoints(rate) + 500000n) / 1000000n;
}
