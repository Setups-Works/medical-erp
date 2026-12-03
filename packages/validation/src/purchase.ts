/**
 * Supplier price list (PTY-11): mirrors SupplierPriceController / SupplierPriceService in meno-api and the
 * supplier_item_rate constraints (V202612031400). The rate is the purchase rate (PTR) before GST; it stays a string
 * (AGENTS.md rule 5): above 0, up to 10 whole digits and 4 decimals. These shape rules are this task's own; Prakalya to
 * confirm.
 */
import { z } from "zod";

/** Same pattern and message as SupplierPriceService in meno-api. */
export const AGREED_RATE_PATTERN = /^(0|[1-9][0-9]{0,9})(\.[0-9]{1,4})?$/;
export const AGREED_RATE_MESSAGE = "Enter a rate above 0, with up to 4 decimals.";

/** Text-level sign check only: no arithmetic on money happens in the browser. */
const isPositive = (v: string) => /[1-9]/.test(v);

export const agreedRateForm = z.object({
  itemId: z.string().min(1, "Choose a medicine."),
  agreedRate: z
    .string()
    .trim()
    .refine((v) => AGREED_RATE_PATTERN.test(v) && isPositive(v), AGREED_RATE_MESSAGE),
});
export type AgreedRateForm = z.input<typeof agreedRateForm>;
export type AgreedRateValues = z.output<typeof agreedRateForm>;
