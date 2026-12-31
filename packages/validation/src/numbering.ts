/**
 * Number series page (PLT-05): mirrors NumberSeriesController in marunthagam-api and the number_series constraints
 * (V202612020900). A number prints as "<prefix>/<yy-yy>/<zero-padded sequence>" (AM/26-27/000001). GST Rule 46: letters,
 * digits, hyphen and slash only, at most 16 characters in all. The 16 is applied to every document type (mine, Prakalya
 * to confirm). Whether a series already exists or a prefix is taken is the API's answer (TENANCY_NUMBER_SERIES_…).
 */
import { z } from "zod";

export const SERIES_PREFIX_PATTERN = /^[A-Z0-9/-]{1,10}$/;
export const SERIES_MAX_PADDING = 9;
/** GST Rule 46: the whole number, including the two slashes and the "yy-yy" of the year. */
export const SERIES_MAX_LENGTH = 16;
/** The "/yy-yy/" between prefix and digits. */
const SERIES_FIXED_LENGTH = 7;

const prefixMessage = "Use up to 10 letters, digits, hyphens or slashes.";
const tooLongMessage = `This format is longer than ${SERIES_MAX_LENGTH} characters, the GST limit.`;

/** Branch, document type and year are chosen when a series is added and fixed afterwards; the rest is editable. */
export const numberSeriesForm = z
  .object({
    branchId: z.string().min(1, "Choose a branch."),
    docType: z.string().min(1, "Choose a document type."),
    fyId: z.string().min(1, "Choose a financial year."),
    prefix: z
      .string()
      .transform((v) => v.trim().toUpperCase())
      .refine((v) => v !== "", "Enter a prefix.")
      .refine((v) => v === "" || SERIES_PREFIX_PATTERN.test(v), prefixMessage),
    padding: z
      .number({ message: "Enter the number of digits." })
      .int("Use a whole number.")
      .min(1, `Use 1 to ${SERIES_MAX_PADDING} digits.`)
      .max(SERIES_MAX_PADDING, `Use 1 to ${SERIES_MAX_PADDING} digits.`),
    /** The first number for a new series, or the next number when editing (it can be raised, never lowered). */
    nextValue: z.number({ message: "Enter a number." }).int("Use a whole number.").min(1, "Start at 1 or more."),
    active: z.boolean(),
  })
  .superRefine((v, ctx) => {
    // Only judge the length when both parts are themselves valid: otherwise they already carry their own message.
    if (!SERIES_PREFIX_PATTERN.test(v.prefix) || !Number.isInteger(v.padding) || v.padding < 1 || v.padding > SERIES_MAX_PADDING) {
      return;
    }
    if (v.prefix.length + SERIES_FIXED_LENGTH + v.padding > SERIES_MAX_LENGTH) {
      ctx.addIssue({ code: "custom", path: ["prefix"], message: tooLongMessage });
    }
    if (v.nextValue >= 10 ** v.padding) {
      ctx.addIssue({ code: "custom", path: ["nextValue"], message: `This number doesn't fit in ${v.padding} digits.` });
    }
  });
export type NumberSeriesForm = z.input<typeof numberSeriesForm>;
export type NumberSeriesValues = z.output<typeof numberSeriesForm>;
