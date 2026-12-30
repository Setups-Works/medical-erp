/**
 * Medicine master (CAT-01): the Edit medicine form. Mirrors ItemUpdateRequest in marunthagam-api ItemController and the
 * item table's constraints (V202611301000): name 1–200, code letters / digits / "/" "_" "-" up to 30, pack quantity a
 * number above zero with up to 3 decimals, HSN 4, 6 or 8 digits, no control characters. Blank optional text means
 * "not set". Whether a code is free is the API's answer (CATALOG_ITEM_CODE_TAKEN); schedules come from the API.
 */
import { z } from "zod";
import { GSTIN_MESSAGES, INDIAN_MOBILE_PATTERN, checkGstin } from "./fields";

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
    marketedBy: text(200),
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
  /** Ids from the API's lists, or a new name the save will add (see the form's helpers); "" = not set. */
  categoryId: z.string(),
  therapeuticClassId: z.string(),
  packUnitId: z.string(),
});
export type ItemForm = z.infer<typeof itemForm>;

/**
 * Master bulk update (PLT-25): mirrors BulkUpdateController / BulkItemChanges in marunthagam-api. One or more fields of the
 * allow-list, one new value each for every medicine the filter matches; a blank value clears the field. Each value
 * follows the Edit medicine form's rule for that field (same messages), so bulk never sends a value the form would
 * refuse. Regulatory fields (schedule, Rx required, manufacturer, name, code) are not here on purpose. The filter is
 * the Medicine list's (search 2+ letters). The previewed count (`expectedCount`) comes from the API, not the form.
 */
export const BULK_ITEM_FIELDS = ["hsnCode", "brand", "dosageForm", "category", "maxDiscountPct"] as const;
export type BulkItemFieldKey = (typeof BULK_ITEM_FIELDS)[number];
export const BULK_STATUS_CHOICES = ["ACTIVE", "INACTIVE", "ALL"] as const;

export const bulkUpdateForm = z.object({
  filter: z
    .object({
      q: z
        .string()
        .trim()
        .refine((v) => v === "" || v.length >= 2, "Type at least 2 letters to search.")
        .refine((v) => v.length <= 100, "Use up to 100 characters."),
      manufacturerId: z.string(),
      dosageForm: text(60),
      schedule: z.string(),
      status: z.enum(BULK_STATUS_CHOICES),
    })
    .partial(),
  changes: z
    .object({
      hsnCode: z
        .string()
        .trim()
        .refine((v) => v === "" || HSN_PATTERN.test(v), "HSN codes have 4, 6 or 8 digits.")
        .optional(),
      brand: text(120).optional(),
      dosageForm: text(60).optional(),
      /** The category's name; a sub-category as "Parent > Name". */
      category: text(203).optional(),
      maxDiscountPct: z
        .string()
        .trim()
        .refine((v) => v === "" || (/^\d{1,3}(\.\d{1,2})?$/.test(v) && Number(v) <= 100), "Enter 0 to 100, with up to 2 decimals.")
        .optional(),
    })
    .strict("You can only change HSN code, brand, dosage form, category and maximum discount in bulk.")
    .refine((c) => BULK_ITEM_FIELDS.some((k) => c[k] !== undefined), "Choose at least one field to change."),
});
export type BulkUpdateForm = z.input<typeof bulkUpdateForm>;
export type BulkUpdateValues = z.output<typeof bulkUpdateForm>;

/**
 * Medicine categories page (CAT-06): mirrors CategoryController and StorageConditionController in marunthagam-api and the
 * item_category / storage_condition constraints (V202612011400): names 1–100, temperatures -100…100 with one decimal,
 * lowest not above highest. Whether a name is free is the API's answer (…_NAME_TAKEN).
 */
const discountPercentPattern = /^\d{1,3}(\.\d{1,2})?$/;

export const categoryForm = z.object({
  name: z.string().trim().min(1, "Enter a name.").max(100, "Use up to 100 characters.").regex(noControl, "Remove special characters."),
  maxDiscountPct: z
    .string()
    .trim()
    .refine((v) => v === "" || discountPercentPattern.test(v), "Enter a percentage from 0 to 100, with up to 2 decimals.")
    .refine((v) => v === "" || !discountPercentPattern.test(v) || Number(v) <= 100, "Enter a percentage from 0 to 100, with up to 2 decimals."),
});
export type CategoryForm = z.infer<typeof categoryForm>;

export const TEMPERATURE_PATTERN = /^-?\d{1,3}(\.\d)?$/;
const temperature = z
  .string()
  .trim()
  .refine((v) => v === "" || TEMPERATURE_PATTERN.test(v), "Enter a number like 8 or 2.5.")
  .refine((v) => v === "" || !TEMPERATURE_PATTERN.test(v) || (Number(v) >= -100 && Number(v) <= 100), "Use a temperature from -100 to 100.");

export const storageConditionForm = z
  .object({
    name: z.string().trim().min(1, "Enter a name.").max(100, "Use up to 100 characters.").regex(noControl, "Remove special characters."),
    minTempC: temperature,
    maxTempC: temperature,
    coldChain: z.boolean(),
    active: z.boolean(),
  })
  .refine((v) => v.minTempC === "" || v.maxTempC === "" || !TEMPERATURE_PATTERN.test(v.minTempC) || !TEMPERATURE_PATTERN.test(v.maxTempC) || Number(v.minTempC) <= Number(v.maxTempC), {
    path: ["minTempC"],
    message: "The lowest temperature can't be above the highest.",
  });
export type StorageConditionForm = z.infer<typeof storageConditionForm>;

/**
 * Generic / salt master (CAT-15): mirrors SaltController and CompositionController in marunthagam-api and the salt /
 * composition_line constraints (V202612011600): salt name 1–150, strength above zero with up to 9 integer digits and 3
 * decimals, 1–10 salts per composition and each salt once. The unit comes from the API's list (strength_unit); whether a
 * salt or composition already exists is the API's answer (…_NAME_TAKEN, …_EXISTS).
 */
export const saltForm = z.object({
  name: z.string().trim().min(1, "Enter the salt name.").max(150, "Use up to 150 characters.").regex(noControl, "Remove special characters."),
});
export type SaltForm = z.infer<typeof saltForm>;

export const STRENGTH_PATTERN = /^\d{1,9}(\.\d{1,3})?$/;
export const MAX_COMPOSITION_LINES = 10;

export const compositionLineForm = z.object({
  /** The picked salt's id; "" while what is typed isn't a listed salt. */
  saltId: z.string().min(1, "Pick a salt from the list."),
  saltName: z.string(),
  strength: z
    .string()
    .trim()
    .min(1, "Enter the strength.")
    .refine((v) => v === "" || STRENGTH_PATTERN.test(v), "Enter a number like 650 or 2.5.")
    .refine((v) => !STRENGTH_PATTERN.test(v) || /[1-9]/.test(v), "Strength must be more than zero."),
  unit: z.string().min(1, "Choose a unit."),
});
export type CompositionLineForm = z.infer<typeof compositionLineForm>;

export const compositionForm = z
  .object({ lines: z.array(compositionLineForm).min(1, "Add at least one salt.").max(MAX_COMPOSITION_LINES, `Use up to ${MAX_COMPOSITION_LINES} salts.`) })
  .superRefine((v, ctx) => {
    const seen = new Set<string>();
    v.lines.forEach((l, i) => {
      if (l.saltId && seen.has(l.saltId)) ctx.addIssue({ code: "custom", path: ["lines", i, "saltId"], message: "Each salt can appear once." });
      seen.add(l.saltId);
    });
  });
export type CompositionForm = z.infer<typeof compositionForm>;

/**
 * Brand master (CAT-16): mirrors BrandController in marunthagam-api and the brand table (V202612011800): name 1–120, no control
 * characters, manufacturer and marketer optional ("" = none). Whether the name is free is the API's answer
 * (CATALOG_BRAND_NAME_TAKEN); the company lists come from the API.
 */
export const brandForm = z.object({
  name: z.string().trim().min(1, "Enter the brand name.").max(120, "Use up to 120 characters.").regex(noControl, "Remove special characters."),
  manufacturerId: z.string(),
  marketerId: z.string(),
  active: z.boolean(),
});
export type BrandForm = z.infer<typeof brandForm>;

/**
 * Manufacturer / marketer master (CAT-16): mirrors ManufacturerController in marunthagam-api and the manufacturer table
 * (V202612011900): name 1–200, at least one of "makes" / "sells", GSTIN in the GSTIN shape with the PAN and check
 * character right, phone an Indian mobile number, email up to 254, address up to 300. Optional fields may be blank. Whether
 * a name or GSTIN is already used, and whether the GSTIN's state code exists, are the API's answers.
 */
export const manufacturerForm = z
  .object({
    name: z.string().trim().min(1, "Enter the company name.").max(200, "Use up to 200 characters.").regex(noControl, "Remove special characters."),
    manufacturer: z.boolean(),
    marketer: z.boolean(),
    gstin: z
      .string()
      .transform((v) => v.trim().toUpperCase())
      .superRefine((v, ctx) => {
        const problem = v === "" ? null : checkGstin(v);
        if (problem) ctx.addIssue({ code: "custom", message: GSTIN_MESSAGES[problem] });
      }),
    contactPerson: text(100),
    phone: z
      .string()
      .transform((v) => v.replace(/[\s-]/g, "").replace(/^(\+91|0)/, ""))
      .refine((v) => v === "" || INDIAN_MOBILE_PATTERN.test(v), "Enter a 10-digit mobile number starting with 6, 7, 8 or 9."),
    email: z
      .string()
      .trim()
      .max(254, "Use up to 254 characters.")
      .refine((v) => v === "" || z.string().email().safeParse(v).success, "Enter a valid email address."),
    address: text(300),
    active: z.boolean(),
  })
  .refine((v) => v.manufacturer || v.marketer, { path: ["manufacturer"], message: "Choose whether it makes medicines, sells them, or both." });
export type ManufacturerForm = z.input<typeof manufacturerForm>;
export type ManufacturerValues = z.output<typeof manufacturerForm>;

/**
 * Drug classification (CAT-03): mirrors ScheduleRuleRequest in marunthagam-api and the schedule_rule table (V202612012000).
 * Marunthagam ships no statutory values, so each choice starts at "not confirmed yet" (UNSET). Retention is whole years from 0 to
 * 100 (a sanity bound, not a legal figure); the source of the rule is free text up to 300 characters.
 */
export const TRI_CHOICES = ["UNSET", "YES", "NO"] as const;
export const scheduleRuleForm = z.object({
  rxRequired: z.enum(TRI_CHOICES),
  registerRequired: z.enum(TRI_CHOICES),
  retentionYears: z
    .string()
    .trim()
    .refine((v) => v === "" || /^\d{1,3}$/.test(v), "Enter whole years, for example 3.")
    .refine((v) => v === "" || !/^\d{1,3}$/.test(v) || Number(v) <= 100, "Use 0 to 100 years."),
  source: text(300),
});
export type ScheduleRuleForm = z.infer<typeof scheduleRuleForm>;

/**
 * Unit master (CAT-17): mirrors NewUnitRequest / UnitUpdateRequest in marunthagam-api UnitController and the unit table
 * (V202612012100): code 1–10 letters or digits, sent trimmed and upper-case (the API stores it upper-case too); name 1–200,
 * no control characters; allowsDecimal = quantities in this unit may have up to 3 decimals (ml), false = whole numbers
 * (tablet, strip). Whether a code or name is free is the API's answer (CATALOG_UNIT_CODE_TAKEN / CATALOG_UNIT_NAME_TAKEN).
 */
export const UNIT_CODE_PATTERN = /^[A-Z0-9]{1,10}$/;
export const unitForm = z.object({
  code: z
    .string()
    .transform((v) => v.trim().toUpperCase())
    .refine((v) => v !== "", "Enter a code.")
    .refine((v) => v === "" || UNIT_CODE_PATTERN.test(v), "Use 1 to 10 letters or digits."),
  name: z.string().trim().min(1, "Enter the unit name.").max(200, "Use up to 200 characters.").regex(noControl, "Remove special characters."),
  allowsDecimal: z.boolean(),
  active: z.boolean(),
});
export type UnitForm = z.input<typeof unitForm>;
export type UnitValues = z.output<typeof unitForm>;

/**
 * Discontinued items (CAT-28): mirrors ItemDiscontinuationController's DiscontinueRequest in marunthagam-api and
 * DiscontinuationRules (the item table's discontinued_* columns, V202612031100). The date is yyyy-MM-dd and not in the
 * future; the reason is 3–200 characters once trimmed; the replacement is optional. "Today" is the caller's local date
 * (an Indian pharmacy's day); the API has the last word (CATALOG_ITEM_DISCONTINUE_DATE_FUTURE, …_REPLACEMENT_INVALID).
 */
export const DISCONTINUE_REASON_MIN = 3;
export const DISCONTINUE_REASON_MAX = 200;
const DISCONTINUE_REASON_MESSAGE = "Give a reason of 3 to 200 characters.";
const DISCONTINUE_DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/;

/** Today as yyyy-MM-dd in the browser's local time (the field is a calendar date, not an instant). */
function localToday(): string {
  const d = new Date();
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export const discontinueForm = z.object({
  discontinuedAt: z
    .string()
    .trim()
    .min(1, "Choose the date it was discontinued.")
    .refine((v) => v === "" || DISCONTINUE_DATE_PATTERN.test(v), "Choose the date it was discontinued.")
    // yyyy-MM-dd strings compare correctly as text.
    .refine((v) => !DISCONTINUE_DATE_PATTERN.test(v) || v <= localToday(), "The date can't be in the future."),
  reason: z
    .string()
    .trim()
    .min(DISCONTINUE_REASON_MIN, DISCONTINUE_REASON_MESSAGE)
    .max(DISCONTINUE_REASON_MAX, DISCONTINUE_REASON_MESSAGE)
    .regex(noControl, "Remove special characters."),
  /** The chosen replacement medicine's id, or "" for none. */
  replacementItemId: z
    .string()
    .trim()
    .refine((v) => v === "" || z.string().uuid().safeParse(v).success, "Choose a replacement from your medicines."),
});
export type DiscontinueForm = z.infer<typeof discontinueForm>;

/**
 * Item merge (CAT-11): mirrors ItemMergeRequest in marunthagam-api ItemController, with the same messages. The versions are
 * the ones the person saw (optimistic lock). That the two medicines match (manufacturer, dosage form, schedule), are
 * active and not merged before is the API's answer (CATALOG_ITEM_MERGE_*).
 */
const mergeVersion = z
  .number({ required_error: "Reload the medicines and try again.", invalid_type_error: "Reload the medicines and try again." })
  .int("Reload the medicines and try again.")
  .min(0, "Reload the medicines and try again.");

export const itemMergeForm = z
  .object({
    keepId: z.string().min(1, "Choose the medicine to keep.").uuid("Choose the medicine to keep."),
    mergeId: z.string().min(1, "Choose the medicine to merge.").uuid("Choose the medicine to merge."),
    keepVersion: mergeVersion,
    mergeVersion,
  })
  .refine((v) => v.keepId !== v.mergeId, { message: "Pick two different medicines to merge.", path: ["mergeId"] });
export type ItemMergeForm = z.infer<typeof itemMergeForm>;
