import { z } from "zod";

/** A return recorded as filed on the portal (ACX-09). */
export const gstFilingForm = z.object({
  returnType: z.enum(["GSTR1", "GSTR3B"]),
  filedOn: z.string().min(1, "Choose the filing date."),
  arn: z.string().trim().max(20),
});
export type GstFilingValues = z.infer<typeof gstFilingForm>;

/** One supplier invoice read from a GSTR-2B file (GST-05). */
export const gstr2bLine = z.object({
  gstin: z.string().regex(/^[0-9]{2}[A-Z0-9]{13}$/),
  name: z.string().max(200).optional(),
  invoiceNo: z.string().min(1).max(40),
  invoiceDate: z.string().optional(),
  taxable: z.string(),
  tax: z.string(),
});
