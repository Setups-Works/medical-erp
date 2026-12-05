/**
 * Free-quantity schemes (PRC-04): mirrors FreeQtySchemeController / FreeQtyRules in meno-api and the free_qty_scheme
 * constraints (V202612041600). Quantities stay strings (no arithmetic in the browser). These rules are the builder's
 * (Hub #1126); Prakalya to confirm.
 */
import { z } from "zod";

/** Same pattern and message as FreeQtyRules: above 0, below 100000, up to 3 decimals. */
export const SCHEME_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
export const SCHEME_QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";
export const SCHEME_NOTES_MAX = 200;
export const SCHEME_DATES_MESSAGE = "The last day can't be before the first day.";
/** The closed list of uses (ck_free_qty_scheme_applies_to), not a business option list. */
export const SCHEME_USES = ["SALE", "PURCHASE", "BOTH"] as const;

/** Text-level sign check only: "0", "0.0", "0.000" are not above 0. */
const isPositive = (v: string) => /[1-9]/.test(v);
const qty = z
  .string()
  .trim()
  .refine((v) => SCHEME_QTY_PATTERN.test(v) && isPositive(v), SCHEME_QTY_MESSAGE);

export const freeQtySchemeForm = z
  .object({
    itemId: z.string().min(1, "Choose a medicine."),
    appliesTo: z.enum(SCHEME_USES, { message: "Choose where the scheme is used." }),
    buyQty: qty,
    freeQty: qty,
    validFrom: z.string().min(1, "Choose the first day."),
    validTo: z.string().optional(),
    active: z.boolean(),
    notes: z.string().trim().max(SCHEME_NOTES_MAX, `Keep notes to ${SCHEME_NOTES_MAX} characters.`).optional(),
  })
  // ISO dates (yyyy-MM-dd) compare correctly as text.
  .refine((v) => !v.validTo || v.validTo >= v.validFrom, { path: ["validTo"], message: SCHEME_DATES_MESSAGE });
export type FreeQtySchemeForm = z.input<typeof freeQtySchemeForm>;
export type FreeQtySchemeValues = z.output<typeof freeQtySchemeForm>;
