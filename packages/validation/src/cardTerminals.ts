import { z } from "zod";

/** A card machine (ADM-02). Mirrors the API's rules. The ID is too short to hold a card number, on purpose. */
export const cardTerminalForm = z.object({
  branchId: z.string().min(1, "Choose a branch."),
  name: z.string().trim().min(1, "Enter a name for the machine.").max(40, "Keep it to 40 characters."),
  provider: z.string().trim().max(60, "Keep it to 60 characters."),
  terminalCode: z.string().trim().regex(/^$|^[A-Za-z0-9]{4,12}$/, "Enter the machine's ID (TID): 4 to 12 letters and digits. Never a card number."),
  active: z.boolean(),
});

export type CardTerminalFormValues = z.output<typeof cardTerminalForm>;
