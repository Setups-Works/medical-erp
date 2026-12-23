import { z } from "zod";

const rate = z.string().regex(/^\d{1,5}(\.\d{1,2})?$/, "Enter a number.").refine((v) => Number(v) <= 10000, "Enter 10000 or less.");

/** The reward rules (PTY-08). */
export const loyaltyProgramForm = z
  .object({ enabled: z.boolean(), pointsPerHundred: rate, pointValue: rate, minRedeemPoints: z.string().regex(/^\d{1,6}$/, "Enter a whole number.") })
  .superRefine((v, ctx) => {
    if (v.enabled && Number(v.pointsPerHundred) <= 0) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["pointsPerHundred"], message: "Enter the points earned per 100." });
  });
export type LoyaltyProgramValues = z.infer<typeof loyaltyProgramForm>;
