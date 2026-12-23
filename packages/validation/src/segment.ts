import { z } from "zod";

const whole = (max: number) => z.string().refine((v) => v === "" || (/^\d+$/.test(v) && Number(v) >= 1 && Number(v) <= max), `Enter a number from 1 to ${max}.`);

/** A rule-based customer group (CRM-10). Empty rules are not used. */
export const segmentForm = z
  .object({
    name: z.string().trim().min(1, "Enter a name.").max(100),
    withinDays: z.string().refine((v) => /^\d+$/.test(v) && Number(v) >= 1 && Number(v) <= 3650, "Enter a number from 1 to 3650."),
    minBills: whole(10000),
    minSpend: z.string().refine((v) => v === "" || (/^\d{1,10}(\.\d{1,2})?$/.test(v) && Number(v) > 0), "Enter an amount."),
    inactiveDays: whole(3650),
    scheduleCode: z.string().trim().max(50),
  })
  .superRefine((v, ctx) => {
    if (!v.minBills && !v.minSpend && !v.inactiveDays && !v.scheduleCode) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["minBills"], message: "Fill in at least one rule." });
  });
export type SegmentValues = z.infer<typeof segmentForm>;
