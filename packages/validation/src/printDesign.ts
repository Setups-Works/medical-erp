import { z } from "zod";

// Print designer (DOC-05). The same rules as the API's checks and the database constraints; the limits come from GET /api/v1/print-designs/options.
export const printDesignForm = (limits: { maxCopies: number; maxLabel: number; maxTerms: number }) =>
  z
    .object({
      fields: z.array(z.string()),
      terms: z.string().trim().max(limits.maxTerms, `Use at most ${limits.maxTerms} characters.`),
      copies: z.string().regex(/^[1-9]$/, "Choose the number of copies.").refine((v) => Number(v) <= limits.maxCopies, `Choose 1 to ${limits.maxCopies} copies.`),
      copyLabels: z.array(z.string().trim().min(1, "Name every copy.").max(limits.maxLabel, `Use at most ${limits.maxLabel} characters.`)),
    })
    .refine((v) => v.copyLabels.length === Number(v.copies), { path: ["copyLabels"], message: "Name every copy." });
