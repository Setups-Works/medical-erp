import { z } from "zod";

/** A business's plan and the suspend / resume reason (PLT-14, PLT-15). Mirrors the API rules. */

export const subscriptionForm = z
  .object({
    planId: z.string().min(1, "Choose a plan."),
    startsOn: z.string(),
    endsOn: z.string(),
    trial: z.boolean(),
  })
  .refine((v) => !v.trial || v.endsOn !== "", { path: ["endsOn"], message: "Enter the date the trial ends." })
  .refine((v) => v.endsOn === "" || v.startsOn === "" || v.endsOn >= v.startsOn, { path: ["endsOn"], message: "The end date can't be before the start date." });
export type SubscriptionFormValues = z.infer<typeof subscriptionForm>;

// eslint-disable-next-line no-control-regex -- the API refuses control characters too
const CONTROL = /[\u0000-\u001f\u007f]/;
export const statusReasonForm = z.object({
  reason: z
    .string()
    .trim()
    .refine((v) => v.length >= 3 && v.length <= 300 && !CONTROL.test(v), "Give a reason of 3 to 300 characters."),
});
export type StatusReasonValues = z.infer<typeof statusReasonForm>;
