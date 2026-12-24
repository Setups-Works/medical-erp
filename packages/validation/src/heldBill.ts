/**
 * Suspended (held) bills (POS-09): mirrors HeldBillRules / HeldBillService in marunthagam-api and the held_bill constraints
 * (V202612083000). A held bill reserves no stock and works out no price or tax: quantity, free quantity, MRP, rate and
 * discount are kept exactly as sent. Numbers stay strings (AGENTS.md rule 5). The limits (lines, open bills) come from
 * the list's `limits`; the fallbacks are used until it has answered.
 */
import { z } from "zod";

export const HELD_DEFAULT_MAX_LINES = 100;
export const HELD_DEFAULT_MAX_OPEN = 50;
export const HELD_LABEL_MAX = 60;
export const HELD_NOTES_MAX = 200;
export const HELD_CUSTOMER_NAME_MAX = 200;
export const HELD_SEARCH_MIN = 2;
/** The list's status filter; the API default is HELD. */
export const HELD_STATUS_FILTERS = ["HELD", "DISCARDED", "ALL"] as const;
export type HeldStatusFilter = (typeof HELD_STATUS_FILTERS)[number];

/** Quantity and free quantity: below 100000, up to 4 decimals. */
export const HELD_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,4})?$/;
export const HELD_QTY_MESSAGE = "Enter a quantity below 100000, with up to 4 decimals.";
/** MRP and rate: 0 or more, below 10 million, up to 4 decimals. */
export const HELD_MONEY_PATTERN = /^(0|[1-9][0-9]{0,6})(\.[0-9]{1,4})?$/;
export const HELD_MONEY_MESSAGE = "Enter an amount of 0 or more and below 10000000, with up to 4 decimals.";
/** Discount percent: 0 to 100, up to 4 decimals. */
export const HELD_PERCENT_PATTERN = /^(100(\.0{1,4})?|(0|[1-9][0-9]?)(\.[0-9]{1,4})?)$/;
export const HELD_PERCENT_MESSAGE = "Enter a discount from 0 to 100, with up to 4 decimals.";

// eslint-disable-next-line no-control-regex -- the point is to refuse control characters
const CONTROL = /[\u0000-\u001f\u007f]/;
const noControl = (v: string) => !CONTROL.test(v);
const NO_CONTROL_MESSAGE = "Remove special characters.";

/** The list's filter as the screen holds it: a search text (2+ letters when set), the status and "only mine". */
export const heldBillFilterSchema = z.object({
  q: z
    .string()
    .trim()
    .max(100, "Search can be up to 100 characters.")
    .refine((v) => v === "" || v.length >= HELD_SEARCH_MIN, `Type at least ${HELD_SEARCH_MIN} letters to search.`),
  status: z.enum(HELD_STATUS_FILTERS),
  mine: z.boolean(),
});
export type HeldBillFilter = z.infer<typeof heldBillFilterSchema>;

const optionalText = (max: number, what: string) =>
  z
    .string()
    .trim()
    .max(max, `Keep the ${what} to ${max} characters.`)
    .refine(noControl, NO_CONTROL_MESSAGE);

export type HeldBillLimits = { maxLines?: number };

/**
 * The hold-a-bill form the POS will use (the Suspended bills page itself never holds one). Builds the schema with the
 * API's own limits. An optional number is an empty string when not set.
 */
export function holdBillFormFor(limits: HeldBillLimits = {}) {
  const maxLines = limits.maxLines ?? HELD_DEFAULT_MAX_LINES;
  const optional = (pattern: RegExp, message: string) => z.string().trim().refine((v) => v === "" || pattern.test(v), message);
  const line = z.object({
    itemId: z.string().min(1, "Choose the medicine."),
    batchId: z.string(),
    qty: z
      .string()
      .trim()
      .refine((v) => HELD_QTY_PATTERN.test(v) && /[1-9]/.test(v), HELD_QTY_MESSAGE),
    freeQty: optional(HELD_QTY_PATTERN, HELD_QTY_MESSAGE),
    mrp: optional(HELD_MONEY_PATTERN, HELD_MONEY_MESSAGE),
    rate: optional(HELD_MONEY_PATTERN, HELD_MONEY_MESSAGE),
    discountPct: optional(HELD_PERCENT_PATTERN, HELD_PERCENT_MESSAGE),
  });
  return z.object({
    branchId: z.string(),
    label: optionalText(HELD_LABEL_MAX, "label"),
    partyId: z.string(),
    customerName: optionalText(HELD_CUSTOMER_NAME_MAX, "customer name"),
    notes: optionalText(HELD_NOTES_MAX, "notes"),
    lines: z
      .array(line)
      .min(1, "Add at least one medicine to the bill.")
      .max(maxLines, `A suspended bill can have at most ${maxLines} medicines. Bill part of it first.`),
  });
}
export type HoldBillForm = z.infer<ReturnType<typeof holdBillFormFor>>;
