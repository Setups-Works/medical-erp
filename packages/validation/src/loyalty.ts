import { z } from "zod";

const rate = z.string().regex(/^\d{1,5}(\.\d{1,2})?$/, "Enter a number.").refine((v) => Number(v) <= 10000, "Enter 10000 or less.");

/** The reward rules (PTY-08). */
export const loyaltyProgramForm = z
  .object({ enabled: z.boolean(), pointsPerHundred: rate, pointValue: rate, minRedeemPoints: z.string().regex(/^\d{1,6}$/, "Enter a whole number.") })
  .superRefine((v, ctx) => {
    if (v.enabled && Number(v.pointsPerHundred) <= 0) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["pointsPerHundred"], message: "Enter the points earned per 100." });
  });
export type LoyaltyProgramValues = z.infer<typeof loyaltyProgramForm>;

/** A redemption or a correction on the points ledger (CRM-04). */
export const loyaltyEntryForm = z
  .object({ type: z.enum(["REDEEM", "ADJUST"]), points: z.string().regex(/^-?\d{1,6}$/, "Enter a whole number."), note: z.string().trim().max(200) })
  .superRefine((v, ctx) => {
    const fail = (path: string, message: string) => ctx.addIssue({ code: z.ZodIssueCode.custom, path: [path], message });
    if (Number(v.points) === 0 || (v.type === "REDEEM" && Number(v.points) < 0)) fail("points", "Enter the number of points.");
    if (v.type === "ADJUST" && !v.note) fail("note", "Say why the points are adjusted.");
  });
export type LoyaltyEntryValues = z.infer<typeof loyaltyEntryForm>;
