import { z } from "zod";

/** A reverse-charge self-invoice (GST-12). */
export const rcmForm = z.object({
  branchId: z.string().min(1, "Choose the branch."),
  docDate: z.string().min(1, "Choose the date."),
  supplierName: z.string().trim().min(1, "Enter the supplier.").max(200),
  supplierGstin: z.string().trim().regex(/^$|^[0-9]{2}[A-Z0-9]{13}$/, "Enter a 15-character GSTIN or leave it empty."),
  description: z.string().trim().min(1, "Say what was supplied.").max(200),
  hsnSac: z.string().regex(/^[0-9]{4,8}$/, "Enter a 4 to 8 digit HSN or SAC."),
  interState: z.boolean(),
  taxable: z.string().regex(/^[0-9]{1,12}(\.[0-9]{1,2})?$/, "Enter the taxable value.").refine((v) => /[1-9]/.test(v), "Enter more than zero."),
  gstRate: z.string().regex(/^(100|[0-9]{1,2}(\.[0-9]{1,3})?)$/, "Enter the GST rate.").refine((v) => /[1-9]/.test(v), "Enter more than zero."),
});
export type RcmValues = z.infer<typeof rcmForm>;

/** Where the duplicate Schedule X prescription is filed (CMP-02). */
export const scheduleXCopyForm = z.object({ fileReference: z.string().trim().min(1, "Say where the copy is filed.").max(80) });
