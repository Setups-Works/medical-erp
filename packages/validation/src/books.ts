import { z } from "zod";

/** A new name for a ledger or ledger group (ACX-15); the API and the database hold the same rules. */
export const accountNameForm = z.object({
  name: z
    .string()
    .trim()
    .min(1, "Enter a name.")
    .max(120, "Use up to 120 characters.")
    // eslint-disable-next-line no-control-regex
    .regex(/^[^\x00-\x1f\x7f]+$/, "Use plain text."),
});
export type AccountNameForm = z.infer<typeof accountNameForm>;
