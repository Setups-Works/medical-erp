/**
 * GST configuration page (GST-09): mirrors TaxRateController / HsnRateController in meno-api and the tax_rate / hsn_tax
 * constraints (V202612021100). Percentages stay strings (AGENTS.md rule 5): 0 to 100, at most 2 decimals. An HSN is
 * 4, 6 or 8 digits (free digits: there is no HSN master yet). No rate is hard-coded here: rates are whatever the
 * accountant records. Overlaps, duplicates and "the rate must cover the start" are the API's answers (TAX_…).
 * These shape rules are this task's own; Prakalya to confirm.
 */
import { z } from "zod";
import { HSN_PATTERN } from "./catalog";
import { isoDate, optional } from "./fields";

/** Same pattern and message as TaxRules in meno-api. */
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
