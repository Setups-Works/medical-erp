import { z } from "zod";

/**
 * A service billed at the counter (POS-26). Mirrors ServiceItemRequest in marunthagam-api. The SAC, GST rate and exemption are the
 * business's own entries: nothing is suggested, because the right rate depends on the service.
 */
export const serviceItemForm = z
  .object({
    name: z.string().trim().min(1, "Enter the name of the service.").max(100, "Keep the name under 100 characters."),
    sacCode: z.string().trim().regex(/^99\d{4}$/, "A service code (SAC) has 6 digits and starts with 99."),
    rate: z.string().trim().regex(/^\d{1,7}(\.\d{1,2})?$/, "Enter an amount like 50 or 50.50.").refine((v) => Number(v) > 0, "Enter an amount above 0."),
    gstExempt: z.boolean(),
    gstRate: z.string().trim(),
    active: z.boolean(),
  })
  .refine((v) => v.gstExempt || (/^\d{1,3}(\.\d{1,2})?$/.test(v.gstRate) && Number(v.gstRate) <= 100), { path: ["gstRate"], message: "Enter the GST rate from 0 to 100, or tick exempt from GST." });

export type ServiceItemFormValues = z.output<typeof serviceItemForm>;
