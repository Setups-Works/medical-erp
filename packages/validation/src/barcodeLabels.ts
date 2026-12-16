/**
 * Barcode label printing (INV-15, /masters/barcodes): the print form. Which sizes, fields and the most labels in one job
 * come from GET /api/v1/barcodes/label-options (config meno.catalog.labels.*), so the limit is passed in, never written
 * here (rule 13). Printing writes nothing, so the API has no print endpoint to answer these: the screen is the only
 * check, and every value it prints is data the person was already allowed to read.
 */
import { z } from "zod";

export const LABEL_ITEM_MESSAGE = "Choose the medicine.";
export const LABEL_BARCODE_MESSAGE = "Choose the barcode to print.";
export const LABEL_SIZE_MESSAGE = "Choose a label size.";
export const LABEL_FIELDS_MESSAGE = "Choose at least one thing to show on the label.";
export const LABEL_COUNT_REQUIRED_MESSAGE = "Enter how many labels to print.";
export const labelCountMessage = (max: number) => `Enter a whole number of labels from 1 to ${max}.`;

/** The number of labels from the text box, or null when it is empty or not a whole number from 1 to `max`. */
export function parseLabelCount(raw: string, max: number): number | null {
  const text = raw.trim();
  if (!/^[0-9]{1,6}$/.test(text)) return null;
  const n = Number(text);
  return n >= 1 && n <= max ? n : null;
}

/** The message for the label count, or null when it is fine. */
export function labelCountProblem(raw: string, max: number): string | null {
  if (!raw.trim()) return LABEL_COUNT_REQUIRED_MESSAGE;
  return parseLabelCount(raw, max) === null ? labelCountMessage(max) : null;
}

/** The print form for a given job limit. `count` stays text until it is checked; the output has the number. */
export function barcodeLabelForm(maxPerJob: number) {
  return z.object({
    itemId: z.string().trim().min(1, LABEL_ITEM_MESSAGE),
    barcode: z.string().trim().min(1, LABEL_BARCODE_MESSAGE),
    sizeCode: z.string().trim().min(1, LABEL_SIZE_MESSAGE),
    fields: z.array(z.string()).min(1, LABEL_FIELDS_MESSAGE),
    count: z
      .string()
      .refine((v) => v.trim() !== "", LABEL_COUNT_REQUIRED_MESSAGE)
      .refine((v) => v.trim() === "" || parseLabelCount(v, maxPerJob) !== null, labelCountMessage(maxPerJob))
      .transform((v) => parseLabelCount(v, maxPerJob) ?? 0),
  });
}
export type BarcodeLabelValues = z.output<ReturnType<typeof barcodeLabelForm>>;
