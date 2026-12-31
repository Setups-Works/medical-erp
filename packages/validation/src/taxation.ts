/**
 * GST configuration page (GST-09): mirrors TaxRateController / HsnRateController in marunthagam-api and the tax_rate / hsn_tax
 * constraints (V202612021100). Percentages stay strings (AGENTS.md rule 5): 0 to 100, at most 2 decimals. An HSN is
 * 4, 6 or 8 digits (free digits: there is no HSN master yet). No rate is hard-coded here: rates are whatever the
 * accountant records. Overlaps, duplicates and "the rate must cover the start" are the API's answers (TAX_…).
 * These shape rules are this task's own; Prakalya to confirm.
 */
import { z } from "zod";
import { HSN_PATTERN } from "./catalog";
import { isoDate, optional } from "./fields";

/** Same pattern and message as TaxRules in marunthagam-api. */
export const PERCENT_PATTERN = /^(100(\.0{1,2})?|[0-9]{1,2}(\.[0-9]{1,2})?)$/;
export const PERCENT_MESSAGE = "Enter a percentage from 0 to 100 with up to 2 decimals.";
export const HSN_MESSAGE = "Enter a 4, 6 or 8 digit HSN code.";
const PERIOD_MESSAGE = "The end date can't be before the start date.";

const percent = z.string().trim().refine((v) => PERCENT_PATTERN.test(v), PERCENT_MESSAGE);
/** Cess may be left empty: the API treats a missing cess as 0. */
const cessPercent = z
  .string()
  .trim()
  .refine((v) => v === "" || PERCENT_PATTERN.test(v), PERCENT_MESSAGE)
  .transform((v) => (v === "" ? "0" : v));

/** ISO dates compare correctly as text. */
function endNotBeforeStart(v: { validFrom: string; validTo?: string | undefined }, ctx: z.RefinementCtx) {
  if (v.validTo && v.validFrom && v.validTo < v.validFrom) {
    ctx.addIssue({ code: "custom", path: ["validTo"], message: PERIOD_MESSAGE });
  }
}

/** A new tax rate. A saved rate is never edited: end it (endDateForm) and add a new one. */
export const taxRateForm = z
  .object({
    rate: percent,
    cess: cessPercent,
    validFrom: isoDate,
    validTo: optional(isoDate),
  })
  .superRefine(endNotBeforeStart);
export type TaxRateForm = z.input<typeof taxRateForm>;
export type TaxRateValues = z.output<typeof taxRateForm>;

/** A new HSN to rate mapping. The tax rate comes from the rates the API lists. */
export const hsnRateForm = z
  .object({
    hsn: z.string().trim().refine((v) => HSN_PATTERN.test(v), HSN_MESSAGE),
    taxRateId: z.string().min(1, "Choose a tax rate."),
    validFrom: isoDate,
    validTo: optional(isoDate),
  })
  .superRefine(endNotBeforeStart);
export type HsnRateForm = z.input<typeof hsnRateForm>;
export type HsnRateValues = z.output<typeof hsnRateForm>;

/** The only change a saved rate or HSN rate allows: its end date. The page checks it against the row's own start. */
export const endDateForm = z.object({ validTo: isoDate });
export type EndDateForm = z.input<typeof endDateForm>;

// ---------------------------------------------------------------- GST rate changes (GST-15)

/** Same limits and messages as RateChangeController / RateChangeRules in marunthagam-api (V202612051000). */
export const RATE_CHANGE_MAX_HSNS = 200;
export const RATE_CHANGE_NOTES_MAX = 200;
const HSN_COUNT_MESSAGE = "Choose 1 to 200 HSN codes.";

/** HSN codes typed or pasted as one text: commas, spaces or new lines between them. */
export function parseHsnList(text: string): string[] {
  return text.split(/[\s,;]+/).map((v) => v.trim()).filter(Boolean);
}

/**
 * A bulk rate change: the HSN codes, the new rate (one of the business's own), the first day it applies and notes.
 * The change date must be today or later (builder's rule, R-50 not confirmed); the API checks it against the
 * business's day, and whether each HSN can take the change.
 */
export const rateChangeForm = z
  .object({
    hsnText: z.string(),
    taxRateId: z.string().min(1, "Choose the new tax rate."),
    effectiveFrom: isoDate,
    notes: z.string().trim().max(RATE_CHANGE_NOTES_MAX, "Keep notes to 200 characters."),
  })
  .superRefine((v, ctx) => {
    const hsns = parseHsnList(v.hsnText);
    if (hsns.length < 1 || hsns.length > RATE_CHANGE_MAX_HSNS) {
      ctx.addIssue({ code: "custom", path: ["hsnText"], message: HSN_COUNT_MESSAGE });
      return;
    }
    const bad = hsns.find((h) => !HSN_PATTERN.test(h));
    if (bad) {
      ctx.addIssue({ code: "custom", path: ["hsnText"], message: `${bad}: ${HSN_MESSAGE}` });
      return;
    }
    const seen = new Set<string>();
    const dup = hsns.find((h) => (seen.has(h) ? true : (seen.add(h), false)));
    if (dup) ctx.addIssue({ code: "custom", path: ["hsnText"], message: `HSN ${dup} is in the list twice. Keep it once.` });
  })
  .transform((v) => ({ hsns: parseHsnList(v.hsnText), taxRateId: v.taxRateId, effectiveFrom: v.effectiveFrom, notes: v.notes }));
export type RateChangeForm = z.input<typeof rateChangeForm>;
export type RateChangeValues = z.output<typeof rateChangeForm>;

// ---------------------------------------------------------------- invoice validation (/gst/validation, GST-11)

/** Longest range one check covers; the API refuses more (TAX_VALIDATION_RANGE_INVALID). A technical bound, not a tax rule. */
export const VALIDATION_MAX_DAYS = 366;

const dayNumber = (iso: string) => Date.UTC(Number(iso.slice(0, 4)), Number(iso.slice(5, 7)) - 1, Number(iso.slice(8, 10))) / 86_400_000;

/** The dates the invoice check covers: both required, To on or after From, at most {@link VALIDATION_MAX_DAYS} days. */
export const validationRangeForm = z
  .object({ from: isoDate, to: isoDate })
  .superRefine((v, ctx) => {
    if (v.to < v.from) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["to"], message: "To must be on or after From." });
    else if (dayNumber(v.to) - dayNumber(v.from) >= VALIDATION_MAX_DAYS) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["to"], message: `Choose at most ${VALIDATION_MAX_DAYS} days.` });
  });
export type ValidationRangeForm = z.input<typeof validationRangeForm>;

// ---------------------------------------------------------------- HSN summary (/gst/hsn-summary, GST-02)

/**
 * The dates one HSN summary covers: both required, From on or before To, at most `maxDays` days counting both ends.
 * `maxDays` is the API's configured window (GET /gst/hsn-summary/options), never a constant here. Messages match the API's
 * TAX_HSN_SUMMARY_RANGE_INVALID and TAX_HSN_SUMMARY_WINDOW_TOO_LONG.
 */
export function hsnSummaryRangeForm(maxDays: number) {
  return z
    .object({ from: z.string().min(1, "Pick the dates."), to: z.string().min(1, "Pick the dates.") })
    .superRefine((v, ctx) => {
      if (!/^\d{4}-\d{2}-\d{2}$/.test(v.from) || !/^\d{4}-\d{2}-\d{2}$/.test(v.to)) return;
      if (v.from > v.to) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["from"], message: "The 'from' date can't be after the 'to' date." });
      else if (dayNumber(v.to) - dayNumber(v.from) + 1 > maxDays) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["to"], message: `Pick a period of at most ${maxDays} days.` });
    });
}
export type HsnSummaryRangeForm = z.input<ReturnType<typeof hsnSummaryRangeForm>>;
