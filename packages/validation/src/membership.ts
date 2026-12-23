import { z } from "zod";

/** A paid membership plan (CRM-08). */
export const membershipPlanForm = z.object({
  name: z.string().trim().min(1, "Enter a name.").max(100),
  fee: z.string().regex(/^\d{1,10}(\.\d{1,2})?$/, "Enter an amount."),
  validityDays: z.string().refine((v) => /^\d+$/.test(v) && Number(v) >= 1 && Number(v) <= 3650, "Enter a number from 1 to 3650."),
  discountPercent: z.string().refine((v) => /^\d{1,3}(\.\d{1,2})?$/.test(v) && Number(v) <= 100, "Enter a percent up to 100."),
  freeDelivery: z.boolean(),
});
export type MembershipPlanValues = z.infer<typeof membershipPlanForm>;
