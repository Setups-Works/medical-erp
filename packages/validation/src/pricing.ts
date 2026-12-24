/**
 * Free-quantity schemes (PRC-04): mirrors FreeQtySchemeController / FreeQtyRules in marunthagam-api and the free_qty_scheme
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

// ---------------------------------------------------------------- trade schemes (PRC-05, PRC-10, WHS-08)
/**
 * Trade schemes (/wholesale/schemes): mirrors TradeSchemeController / TradeSchemeRules in marunthagam-api and the
 * trade_scheme constraints (V202612183400). Amounts and percentages stay strings (no arithmetic in the browser).
 * These rules are the builder's (Hub #1338); Prakalya to confirm.
 */
export const TRADE_PCT_PATTERN = /^(0|[1-9][0-9]{0,2})(\.[0-9]{1,2})?$/;
export const TRADE_PCT_MESSAGE = "Enter a percentage above 0 and up to 100, with up to 2 decimals.";
export const TRADE_AMOUNT_PATTERN = /^(0|[1-9][0-9]{0,9})(\.[0-9]{1,2})?$/;
export const TRADE_AMOUNT_MESSAGE = "Enter an amount above 0, with up to 2 decimals.";
export const TRADE_NAME_MAX = 80;
export const TRADE_NOTES_MAX = 200;
/** The closed list of kinds (ck_trade_scheme_kind), not a business option list. */
export const TRADE_KINDS = ["ITEM_PERCENT", "VALUE_PERCENT", "VALUE_FREE_GOODS"] as const;

const tradePct = z
  .string()
  .trim()
  .refine((v) => TRADE_PCT_PATTERN.test(v) && isPositive(v) && Number(v) <= 100, TRADE_PCT_MESSAGE);
const tradeAmount = z
  .string()
  .trim()
  .refine((v) => TRADE_AMOUNT_PATTERN.test(v) && isPositive(v), TRADE_AMOUNT_MESSAGE);

export const tradeSchemeForm = z
  .object({
    name: z.string().trim().min(1, "Give the scheme a name.").max(TRADE_NAME_MAX, `Keep the name to ${TRADE_NAME_MAX} characters.`),
    kind: z.enum(TRADE_KINDS, { message: "Choose the kind of scheme." }),
    itemId: z.string().optional(),
    partyId: z.string().optional(),
    minSpend: z.string().trim().optional(),
    discountPct: z.string().trim().optional(),
    freeItemId: z.string().optional(),
    freeQty: z.string().trim().optional(),
    validFrom: z.string().min(1, "Choose the first day."),
    validTo: z.string().optional(),
    active: z.boolean(),
    notes: z.string().trim().max(TRADE_NOTES_MAX, `Keep notes to ${TRADE_NOTES_MAX} characters.`).optional(),
  })
  .superRefine((v, ctx) => {
    const need = (path: keyof typeof v, ok: boolean, message: string) => {
      if (!ok) ctx.addIssue({ code: "custom", path: [path], message });
    };
    if (v.validTo && v.validTo < v.validFrom) need("validTo", false, SCHEME_DATES_MESSAGE);
    if (v.kind === "ITEM_PERCENT") need("itemId", Boolean(v.itemId), "Choose the medicine this scheme is for.");
    if (v.kind !== "VALUE_FREE_GOODS") need("discountPct", tradePct.safeParse(v.discountPct ?? "").success, TRADE_PCT_MESSAGE);
    if (v.kind !== "ITEM_PERCENT") need("minSpend", tradeAmount.safeParse(v.minSpend ?? "").success, TRADE_AMOUNT_MESSAGE);
    if (v.kind === "VALUE_FREE_GOODS") {
      need("freeItemId", Boolean(v.freeItemId), "Choose the medicine given free.");
      need("freeQty", qty.safeParse(v.freeQty ?? "").success, SCHEME_QTY_MESSAGE);
    }
  });
export type TradeSchemeForm = z.input<typeof tradeSchemeForm>;
export type TradeSchemeValues = z.output<typeof tradeSchemeForm>;

/** One line of the "check a bill" panel: a medicine and its value before scheme discounts and GST. */
export const billLineAmount = z.string().trim().refine((v) => /^(0|[1-9][0-9]{0,9})(\.[0-9]{1,2})?$/.test(v), "Enter an amount, with up to 2 decimals.");
