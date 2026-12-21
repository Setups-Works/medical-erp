import { z } from "zod";

/** An expense or other income entry (ACC-05, ACX-02). The server checks the same rules. */
export const cashEntryForm = z.object({
  date: z.string().min(1, "Enter the date."),
  accountId: z.string().min(1, "Choose a ledger."),
  moneyId: z.string().min(1, "Choose a cash or bank ledger."),
  amount: z
    .string()
    .trim()
    .regex(/^\d{1,12}(\.\d{1,2})?$/, "Enter an amount above zero with up to 2 decimals.")
    .refine((v) => !/^0*(\.0*)?$/.test(v), "Enter an amount above zero with up to 2 decimals."),
  narration: z.string().trim().max(200, "Keep the note to 200 characters."),
});
export type CashEntryForm = z.infer<typeof cashEntryForm>;
