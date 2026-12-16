import { z } from "zod";

/** The short book (MKT-01). Mirrors the API: a quantity is optional decimal text above 0. */
export const shortBookForm = z.object({
  itemId: z.string().min(1, "Choose a medicine."),
  qty: z.string().trim().refine((v) => v === "" || (/^\d{1,10}(\.\d{1,3})?$/.test(v) && !/^0+(\.0+)?$/.test(v)), "Enter a quantity above 0, with up to 3 decimals."),
  note: z.string().trim().max(200, "Keep the note under 200 characters."),
});

export type ShortBookForm = z.infer<typeof shortBookForm>;
