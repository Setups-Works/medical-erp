/**
 * Settings home (/admin, PLT-13): mirrors SettingsController / TenantSettingsService and RoleDiscountLimitController in
 * marunthagam-api. Business settings are defined by data (label, type, limits, options come from GET /api/v1/settings), so the
 * form schema is built from those definitions at runtime; nothing about a particular setting is written here.
 * Discount limit: 0 to 100 with at most 2 decimals, empty = no cap (@DecimalMin/@DecimalMax/@Digits(3, 2)).
 */
import { z } from "zod";

export const DISCOUNT_LIMIT_MESSAGE = "Enter a percentage from 0 to 100 with at most 2 decimals.";
const DISCOUNT_PATTERN = /^\d{1,3}(\.\d{1,2})?$/;

/** The limit as typed: empty means "no cap" (null); anything else must be 0 to 100 with at most 2 decimals. */
export const discountLimitForm = z.object({
  maxDiscountPct: z
    .string()
    .trim()
    .refine((v) => v === "" || (DISCOUNT_PATTERN.test(v) && Number(v) <= 100), DISCOUNT_LIMIT_MESSAGE)
    .transform((v) => (v === "" ? null : v)),
});
export type DiscountLimitForm = z.input<typeof discountLimitForm>;
export type DiscountLimitValues = z.output<typeof discountLimitForm>;

/** What the form needs to know about one setting, straight from the API. */
export type SettingFieldDefinition = {
  key?: string;
  type?: string;
  min?: number | null;
  max?: number | null;
  /** TEXT only: a regular expression a non-empty value must match (the API's own rule, e.g. the UPI ID). */
  pattern?: string | null;
  options?: { code?: string }[] | null;
};

/** Form field names can't contain "." (react-hook-form reads it as nesting), so "stock.near_expiry_days" becomes "stock__near_expiry_days". */
export const settingFieldName = (key: string): string => key.replace(/\./g, "__");

/** One value, as the text the API stores: "true" / "false", a whole number, an option code, or free text. */
export function settingValueSchema(def: SettingFieldDefinition): z.ZodType<string> {
  switch (def.type) {
    case "BOOLEAN":
      return z.enum(["true", "false"], { message: "Choose on or off." });
    case "INTEGER": {
      const min = def.min ?? 0;
      const max = def.max;
      const range = max == null ? `Enter a whole number, ${min} or more.` : `Enter a whole number from ${min} to ${max}.`;
      return z
        .string()
        .trim()
        .refine((v) => /^\d{1,9}$/.test(v) && Number(v) >= min && (max == null || Number(v) <= max), range);
    }
    case "LIST": {
      const codes = (def.options ?? []).map((o) => o.code ?? "");
      return z.string().refine((v) => codes.includes(v), "Choose one of the options.");
    }
    case "TEXT": {
      // The API's rule: up to `max` characters, no spaces at the ends, no control characters (a line break is fine),
      // empty allowed (that part of the bill is left out), and the definition's pattern when something is typed.
      const max = def.max ?? 1000;
      const pattern = def.pattern ? new RegExp(def.pattern) : null;
      return z
        .string()
        .trim()
        .max(max, `Use ${max} characters or fewer.`)
        // eslint-disable-next-line no-control-regex -- rejecting control characters is the point
        .refine((v) => !/[\u0000-\u0009\u000B-\u001F\u007F-\u009F]/.test(v), "Remove special characters.")
        .refine((v) => v === "" || !pattern || pattern.test(v), "That doesn’t look right. Check it and try again.");
    }
    default:
      return z.string();
  }
}

/** The whole settings form: one text value per setting, validated by its own definition. */
export function settingsForm(defs: readonly SettingFieldDefinition[]) {
  const shape: Record<string, z.ZodType<string>> = {};
  for (const d of defs) if (d.key) shape[settingFieldName(d.key)] = settingValueSchema(d);
  return z.object(shape);
}
