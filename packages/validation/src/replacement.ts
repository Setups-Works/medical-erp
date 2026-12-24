import { z } from "zod";

// ---------------------------------------------------------------- replacement management (RET-07): mirrors ReplacementRules / ReplacementService in marunthagam-api

export const REPLACEMENT_NOTES_DEFAULT_MAX = 300;
export const REPLACEMENT_REASON_DEFAULT_MAX = 200;
export const REPLACEMENT_QTY_PATTERN = /^[0-9]{1,9}(\.[0-9]{1,4})?$/;
export const REPLACEMENT_QTY_MESSAGE = "Enter a quantity above 0 with up to 4 decimals.";

/** A quantity as typed: above 0, up to 9 digits and 4 decimals, and (when `max` is given) not above it. Compared as text-decimals, never as floats. */
export const replacementQty = (max?: string) =>
  z
    .string()
    .trim()
    .refine((v) => REPLACEMENT_QTY_PATTERN.test(v) && /[1-9]/.test(v), REPLACEMENT_QTY_MESSAGE)
    .refine((v) => !max || !REPLACEMENT_QTY_PATTERN.test(v) || cmp(v, max) <= 0, `At most ${max}.`);

/** Compares two non-negative decimal strings exactly. */
function cmp(a: string, b: string): number {
  const [ai = "0", af = ""] = a.split(".");
  const [bi = "0", bf = ""] = b.split(".");
  const x = BigInt(ai + af.padEnd(4, "0").slice(0, 4)) ;
  const y = BigInt(bi + bf.padEnd(4, "0").slice(0, 4));
  return x < y ? -1 : x > y ? 1 : 0;
}

export const replacementNotesFor = (max = REPLACEMENT_NOTES_DEFAULT_MAX) => z.string().trim().max(max, `Use at most ${max} characters.`);

export const replacementCancelFor = (max = REPLACEMENT_REASON_DEFAULT_MAX) =>
  z.object({ reason: z.string().trim().min(1, "Give a reason.").max(max, `Use at most ${max} characters.`) });
