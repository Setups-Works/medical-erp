/**
 * Stock transfers between branches (INV-08): mirrors StockTransferService in marunthagam-api (two different branches, at least one
 * medicine, quantity above 0 and below 100000 with up to 3 decimals, notes, a cancel reason). The API checks every rule again.
 */
import { z } from "zod";

export const TRANSFER_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
export const TRANSFER_QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";
export const TRANSFER_NOTES_MAX = 300;
const noControl = (v: string) => !/\p{Cc}/u.test(v);

export function transferFormFor(maxLines = 200) {
  return z
    .object({
      fromBranchId: z.string().min(1, "Choose the branch to send from."),
      toBranchId: z.string().min(1, "Choose the branch to send to."),
      notes: z.string().trim().max(TRANSFER_NOTES_MAX, `Notes can be up to ${TRANSFER_NOTES_MAX} characters.`).refine(noControl, "Notes can't contain line breaks.").optional(),
      lines: z
        .array(
          z.object({
            itemId: z.string().min(1, "Choose a medicine."),
            itemName: z.string().optional(),
            qty: z.string().trim().refine((v) => TRANSFER_QTY_PATTERN.test(v) && /[1-9]/.test(v), TRANSFER_QTY_MESSAGE),
          }),
        )
        .min(1, "Add at least one medicine to send.")
        .max(maxLines, `A transfer can have at most ${maxLines} medicines.`)
        .superRefine((lines, ctx) => {
          const seen = new Set<string>();
          lines.forEach((l, i) => {
            if (l.itemId && seen.has(l.itemId)) ctx.addIssue({ code: "custom", path: [i, "itemId"], message: "This medicine is already on the transfer. Change its quantity instead." });
            seen.add(l.itemId);
          });
        }),
    })
    .refine((v) => !v.fromBranchId || v.fromBranchId !== v.toBranchId, { path: ["toBranchId"], message: "Choose two different branches." });
}
export type TransferForm = z.input<ReturnType<typeof transferFormFor>>;
export type TransferValues = z.output<ReturnType<typeof transferFormFor>>;

export const transferReasonForm = z.object({
  reason: z.string().trim().min(3, "Give a reason of 3 to 200 characters.").max(200, "Give a reason of 3 to 200 characters.").refine(noControl, "A reason can't contain line breaks."),
});
