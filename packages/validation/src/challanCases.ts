/**
 * Cases (parcels) of a delivery challan (WHS-20): mirrors ChallanParcelService. A case holds at least one line; a quantity is above 0 and below 100000
 * with up to 3 decimals; the weight in kg is optional, above 0 with up to 3 decimals; a note is up to 200 characters on one line.
 */
import { z } from "zod";

export const CASE_NOTE_MAX = 200;
export const CASE_QTY_PATTERN = /^\d{1,5}(\.\d{1,3})?$/;

const qty = z.string().trim().regex(CASE_QTY_PATTERN, "Enter a quantity above 0, up to 3 decimals.").refine((v) => Number(v) > 0, "Enter a quantity above 0.");

export const challanCaseForm = z.object({
  weightKg: z
    .string()
    .trim()
    .refine((v) => v === "" || (CASE_QTY_PATTERN.test(v) && Number(v) > 0), "Enter the weight in kg above 0, up to 3 decimals, or leave it empty."),
  note: z.string().trim().max(CASE_NOTE_MAX, `Write up to ${CASE_NOTE_MAX} characters.`),
  lines: z
    .array(z.object({ lineNo: z.number().int().min(1, "Choose a line."), qty }))
    .min(1, "Put at least one medicine in the case.")
    .superRefine((rows, ctx) => {
      const seen = new Set<number>();
      rows.forEach((r, i) => {
        if (seen.has(r.lineNo)) ctx.addIssue({ code: "custom", path: [i, "lineNo"], message: "A line appears twice in this case." });
        seen.add(r.lineNo);
      });
    }),
});
export type ChallanCaseForm = z.input<typeof challanCaseForm>;

export const podFilter = z
  .object({ from: z.string(), to: z.string() })
  .refine((v) => !v.from || !v.to || v.from <= v.to, { path: ["to"], message: "The 'to' date can't be before the 'from' date." });
