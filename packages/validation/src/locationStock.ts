import { z } from "zod";

const noControl = /^[^\p{Cc}]*$/u;

/** The form value for "not assigned to a warehouse": the API takes null for it. */
export const NOT_ASSIGNED = "none";

/**
 * Move stock between two locations of one branch (MKT-06): mirrors LocationStockController / LocationStockRules in
 * marunthagam-api. Quantity above 0 with up to 4 decimals (numeric(18,4)); the note is optional, 3 to 200 characters. Whether
 * the source holds that much, and whether both ends belong to the batch's branch, is the API's answer.
 */
export const locationMoveForm = z
  .object({
    batchId: z.string().min(1, "Choose a batch."),
    from: z.string().min(1, "Choose where the stock is now."),
    to: z.string().min(1, "Choose where it is going."),
    qty: z
      .string()
      .trim()
      .regex(/^[0-9]{1,14}(\.[0-9]{1,4})?$/, "Use a number with up to 4 decimals, like 12 or 2.5.")
      .refine((v) => Number(v) > 0, "Enter a quantity above 0."),
    note: z
      .string()
      .trim()
      .max(200, "Use up to 200 characters.")
      .regex(noControl, "Remove special characters.")
      .refine((v) => v === "" || v.length >= 3, "Write at least 3 characters, or leave it empty."),
  })
  .refine((v) => v.from !== v.to, { path: ["to"], message: "Choose a different location." });
export type LocationMoveForm = z.infer<typeof locationMoveForm>;
