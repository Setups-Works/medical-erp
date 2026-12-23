import { z } from "zod";

/** Refill reminder settings (PTY-09). */
export const refillForm = z
  .object({
    template: z.string().regex(/^$|^[a-z0-9_]{1,80}$/, "Use the template name: small letters, numbers and _."),
    daysBefore: z.string().refine((v) => /^\d{1,2}$/.test(v) && Number(v) <= 30, "Enter 0 to 30."),
    automatic: z.boolean(),
  })
  .superRefine((v, ctx) => {
    if (v.automatic && !v.template) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["template"], message: "Choose a template to send automatically." });
  });
export type RefillValues = z.infer<typeof refillForm>;
