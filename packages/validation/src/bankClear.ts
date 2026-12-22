/** Marking bank entries as cleared (ACX-08): mirrors BankDashboardService. The API also checks the day against each entry's own date. */
import { z } from "zod";

export const bankClearForm = (today: string) =>
  z.object({ clearedOn: z.string().min(1, "Enter the day the bank cleared it.").refine((d) => d <= today, "The cleared date can't be in the future.") });
export type BankClearForm = z.infer<ReturnType<typeof bankClearForm>>;
