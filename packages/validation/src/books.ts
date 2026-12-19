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

/** A ledger's opening balance (ACX-03): rupees with up to 2 decimals; zero clears it, anything above needs Dr or Cr. */
export const ledgerOpeningForm = z
  .object({
    amount: z.string().trim().regex(/^\d{1,12}(\.\d{1,2})?$/, "Enter an amount in rupees with up to 2 decimals."),
    side: z.enum(["DR", "CR", ""]),
  })
  .refine((v) => /^0*(\.0*)?$/.test(v.amount) || v.side !== "", { message: "Choose Dr or Cr.", path: ["side"] });
export type LedgerOpeningForm = z.infer<typeof ledgerOpeningForm>;
