/**
 * Medicine master (CAT-01): the Edit medicine form. Mirrors ItemUpdateRequest in meno-api ItemController and the
 * item table's constraints (V202611301000): name 1–200, code letters / digits / "/" "_" "-" up to 30, pack quantity a
 * number above zero with up to 3 decimals, HSN 4, 6 or 8 digits, no control characters. Blank optional text means
 * "not set". Whether a code is free is the API's answer (CATALOG_ITEM_CODE_TAKEN); schedules come from the API.
 */
import { z } from "zod";

// eslint-disable-next-line no-control-regex
const noControl = /^[^\u0000-\u001f\u007f]*$/;
const text = (max: number) => z.string().trim().max(max, `Use up to ${max} characters.`).regex(noControl, "Remove special characters.");

export const ITEM_CODE_PATTERN = /^[A-Za-z0-9/_-]*$/;
export const PACK_QUANTITY_PATTERN = /^\d{1,11}(\.\d{1,3})?$/;
export const HSN_PATTERN = /^[0-9]{4}([0-9]{2}){0,2}$/;

/** Rx required as the form holds it: not confirmed yet, yes or no (the API takes null / true / false). */
export const RX_CHOICES = ["UNSET", "YES", "NO"] as const;

export const itemForm = z.object({
  name: z.string().trim().min(1, "Enter the medicine name.").max(200, "Use up to 200 characters.").regex(noControl, "Remove special characters."),
  printName: text(200),
  code: z.string().trim().max(30, "Use up to 30 characters.").regex(ITEM_CODE_PATTERN, "Use letters, digits, / _ or - only."),
  brand: text(120),
  genericName: text(300),
  manufacturerName: text(200),
  composition: text(500),
  dosageForm: text(60),
  packType: text(40),
  packQuantity: z
    .string()
    .trim()
    .refine((v) => v === "" || PACK_QUANTITY_PATTERN.test(v), "Enter a number like 10 or 2.5.")
    .refine((v) => v === "" || !PACK_QUANTITY_PATTERN.test(v) || /[1-9]/.test(v), "Pack quantity must be more than zero."),
  packLabel: text(120),
  /** A schedule code from the API, or "" while a pharmacist hasn't confirmed it. */
  schedule: z.string(),
  rxRequired: z.enum(RX_CHOICES),
  hsnCode: z
    .string()
    .trim()
    .refine((v) => v === "" || HSN_PATTERN.test(v), "HSN codes have 4, 6 or 8 digits."),
  active: z.boolean(),
});
export type ItemForm = z.infer<typeof itemForm>;
